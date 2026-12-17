package de.quest.reward;

import de.quest.data.*;
import de.quest.economy.CurrencyService;
import de.quest.network.RewardPayloads;
import de.quest.quest.repeatable.RepeatableTargetProfile;
import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** One authoritative path for acceptance snapshots, extra currency and lossless item escrow. */
public final class VanillaRewardService {
    private record Pending(ServerLevel world, String identity, boolean admin, ServerLevel location, Vec3 position, long expires) { }
    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private record AutomaticDelivery(ServerPlayer player,ListTag claims,int first) {
        boolean matches(ListTag current) {
            return claims!=null && current.size()>=claims.size()
                    && current.subList(0,claims.size()).equals(claims);
        }
    }
    private static final Map<UUID, AutomaticDelivery> AUTO_DELIVERY = new LinkedHashMap<>();
    private static final RewardChoiceSessions SESSIONS = new RewardChoiceSessions();
    public static void register() { RewardItemDelivery.register(); }
    public static void scheduleDelivery(ServerPlayer player) {
        AUTO_DELIVERY.putIfAbsent(player.getUUID(),new AutomaticDelivery(player,null,0));
    }

    private static void scheduleQuestDelivery(ServerPlayer player,ListTag claims,int first) {
        var previous=AUTO_DELIVERY.get(player.getUUID());
        if (previous!=null && previous.matches(claims)) first=previous.first();
        AUTO_DELIVERY.put(player.getUUID(),new AutomaticDelivery(player,claims.copy(),first));
    }

    /** Check before consuming turn-in items. The server thread keeps the capacity stable until completion. */
    public static boolean canQueueQuestGoods(ServerLevel world, ServerPlayer player, int stacks, boolean notifyPlayer) {
        if (stacks == 0) return true;
        if (!de.quest.shrine.VillageIntroRequestService.blocksActions(world, player.getUUID())
                && state(world, player.getUUID()).canEnqueue(stacks)) return true;
        if (notifyPlayer) player.sendSystemMessage(Component.translatable("quest.village-quest.reward.queue_full"), false);
        return false;
    }

    /** Do not deliver until the caller has published the completion and any one-time awards. */
    public static boolean queueQuestGoods(ServerLevel world, ServerPlayer player, ItemStack... goods) {
        var items = java.util.Arrays.stream(goods).filter(item -> !item.isEmpty()).toList();
        if (items.isEmpty()) return true;
        if (!queueItems(world, player, items)) return false;
        var claims = state(world, player.getUUID()).pending();
        scheduleQuestDelivery(player, claims, claims.size() - items.size());
        return true;
    }
    public static void clearPersonalSession(UUID player) { PENDING.remove(player); SESSIONS.clear(player); AUTO_DELIVERY.remove(player); }
    public static PlayerRewardState state(ServerLevel world, UUID player) { return QuestState.get(world.getServer()).getPlayerData(player).vanillaRewards(); }
    public static String dailyIdentity(String type) { return type + ":" + de.quest.util.QuestCalendarService.currentDay(); }
    public static String weeklyIdentity(String type) { return type + ":" + de.quest.util.QuestCalendarService.currentWeekCycle(); }
    public static boolean prepare(ServerLevel world, ServerPlayer player, String slot, String key, String identity,
                                  RepeatableTargetProfile profile, Runnable resume) {
        var all = VanillaRewardRegistry.options(key, profile);
        if (all.isEmpty()) {
            state(world,player.getUUID()).forget(slot); QuestState.get(world.getServer()).setDirty(); return true;
        }
        var state = state(world, player.getUUID());
        var existing = state.snapshot(slot, identity);
        if (!existing.isEmpty()) return state.writable() && !existing.getBooleanOr("redeemed", true);
        if (!state.canAccept()) { de.quest.network.GameplayStatsEvent.send(player,"reject","acceptance",state.choiceCount() >= PlayerRewardState.MAX_OPEN_CHOICES ? "capacity" : "unavailable"); player.sendSystemMessage(Component.translatable(state.choiceCount() >= PlayerRewardState.MAX_OPEN_CHOICES
                ? "reward.village-quest.backlog_full" : "reward.village-quest.unavailable", PlayerRewardState.MAX_OPEN_CHOICES), false); return false; }
        var snapshot = new CompoundTag(); snapshot.putString("key", key); snapshot.putInt("version", 1);
        var choices = new ListTag();
        for (var option : all) {
            if (option.diamondGate() && !PlayerProgressionSignals.diamonds(player)) continue;
            var choice = new CompoundTag(); choice.putString("option", option.id()); choice.putLong("currency", option.currency());
            var goods=key.equals("friends:lutte")?RewardItems.lutteTool(world.registryAccess(),option):RewardItems.create(world,option.goods());
            choice.put("items", RewardItems.encode(world, goods));
            choice.put("summaryComponent", ComponentSerialization.CODEC.encodeStart(NbtOps.INSTANCE, summary(option)).getOrThrow());
            var lines = new ListTag();
            for (var line : describe(option)) lines.add(ComponentSerialization.CODEC.encodeStart(NbtOps.INSTANCE, line).getOrThrow());
            choice.put("lines", lines); choices.add(choice);
        }
        snapshot.put("choices", choices);
        boolean accepted = state.accept(slot, identity, snapshot);
        if (accepted) QuestState.get(world.getServer()).setDirty();
        return accepted;
    }
    private static void openEarned(ServerLevel world, ServerPlayer player) { openEarned(world,player,null); }
    private static void openEarned(ServerLevel world, ServerPlayer player, String instance) {
        var state = state(world, player.getUUID());
        if (!state.writable() || !player.isAlive() || player.isSpectator() || state.earned().isEmpty()) return;
        var offer = instance == null ? (CompoundTag) state.earned().getFirst() : state.earned().stream()
                .map(raw -> (CompoundTag)raw).filter(saved -> saved.getStringOr("instance", "").equals(instance)).findFirst().orElse(null);
        if (offer == null) return;
        boolean admin = offer.getStringOr("slot", "").equals("admin_reward_test");
        if (admin && !world.getServer().getPlayerList().isOp(player.nameAndId())) return;
        var choices = new ArrayList<RewardPayloads.Choice>();
        for (var entry : offer.getListOrEmpty("choices")) {
            var choice = (CompoundTag) entry; var lines = new ArrayList<Component>();
            for (var line : choice.getListOrEmpty("lines"))
                lines.add(ComponentSerialization.CODEC.parse(NbtOps.INSTANCE, line).getOrThrow());
            var items = new ArrayList<ItemStack>();
            for (var item : choice.getListOrEmpty("items")) items.add(RewardItems.decode(world, item));
            choices.add(new RewardPayloads.Choice(choice.getStringOr("option", ""), List.copyOf(lines), choice.getLongOr("currency", 0), items));
        }
        String identity = offer.getStringOr("instance", "");
        var ticket = SESSIONS.open(player.getUUID(), identity, choices.stream().map(RewardPayloads.Choice::id).collect(java.util.stream.Collectors.toSet()), world.getGameTime());
        PENDING.put(player.getUUID(), new Pending(world, identity, admin, player.level(), player.position(), ticket.expires()));
        String preferred = state.preference().isEmpty() ? PlayerProgressionSignals.recommendation(player) : state.preference();
        if (!ticket.options().contains(preferred)) preferred = choices.getFirst().id();
        ServerPlayNetworking.send(player, new RewardPayloads.View(ticket.token(), offer.getStringOr("key", ""), List.copyOf(choices), preferred));
    }
    public static void handle(ServerPlayer player, RewardPayloads.Action action) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(player.level(),player.getUUID())) return;
        var pending = PENDING.get(player.getUUID());
        if (pending == null || !player.isAlive() || player.isSpectator() || player.level() != pending.location()
                || player.position().distanceToSqr(pending.position()) > 144 || pending.world().getServer() != player.level().getServer()
                || (pending.admin() && !pending.world().getServer().getPlayerList().isOp(player.nameAndId()))) return;
        if (!SESSIONS.consume(player.getUUID(), action.session(), pending.identity(), action.option(), pending.world().getGameTime())) return;
        PENDING.remove(player.getUUID());
        var state = state(pending.world(), player.getUUID());
        var choice = state.takeChoice(pending.identity(), action.option());
        if (choice.isEmpty()) return;
        state.preference(action.option()); pay(pending.world(), player, choice);
        if (de.quest.questmaster.QuestMasterUiService.isOpen(player.getUUID()))
            de.quest.questmaster.QuestMasterUiService.refreshIfOpen(pending.world(),player);
        // The client closes the submitted screen; further earned choices reopen through /vq rewards claim.
    }
    public static void onTick(MinecraftServer server) {
        var deliveries = AUTO_DELIVERY.values().iterator();
        while (deliveries.hasNext()) {
            var delivery = deliveries.next();
            var player = delivery.player();
            if (player.level().getServer() != server) continue;
            deliveries.remove();
            if (server.getPlayerList().getPlayer(player.getUUID()) != player) continue;
            try {
                if (delivery.claims()==null) deliverPending(player.level(), player);
                else if (delivery.matches(state(player.level(),player.getUUID()).pending()))
                    deliverPending(player.level(),player,true,delivery.first(),delivery.claims().size());
            } catch (RuntimeException unavailable) {
                de.quest.VillageQuest.LOGGER.warn("Automatic reward delivery could not finish for {}", player.getUUID(), unavailable);
            }
            break;
        }
        PENDING.entrySet().removeIf(e -> {
            var pending = e.getValue();
            boolean remove = pending.world().getServer() != server || server.getPlayerList().getPlayer(e.getKey()) == null || pending.world().getGameTime() > pending.expires();
            if (remove) SESSIONS.clear(e.getKey()); return remove;
        });
    }
    public static void complete(ServerLevel world, ServerPlayer player, String slot, String identity) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,player.getUUID())) return;
        var state = state(world, player.getUUID()); var snapshot = state.snapshot(slot, identity);
        if (!state.writable() || snapshot.isEmpty() || snapshot.getBooleanOr("redeemed", true)) return;
        if (snapshot.contains("choices")) {
            if (state.earn(slot, identity)) {
                QuestState.get(world.getServer()).setDirty();
                player.sendSystemMessage(Component.translatable("reward.village-quest.choice_pending")
                        .withStyle(style -> style.withColor(ChatFormatting.GOLD).withClickEvent(new ClickEvent.RunCommand("/vq rewards claim"))), false);
                openEarned(world, player);
            }
            return;
        }
        snapshot = state.redeem(slot, identity);
        if (!snapshot.isEmpty()) pay(world, player, snapshot);
    }
    private static void pay(ServerLevel world, ServerPlayer player, CompoundTag snapshot) {
        var state = state(world, player.getUUID()); var pending = state.pending(); var items = snapshot.getListOrEmpty("items");
        if (pending.size() + items.size() > PlayerRewardState.MAX_PENDING) throw new IllegalStateException("Reward queue reservation exceeded");
        for (var item : items) pending.add(item.copy());
        state.pending(pending); QuestState.get(world.getServer()).setDirty();
        long amount = snapshot.getLongOr("currency", 0);
        if (amount > 0) CurrencyService.addBalance(world, player.getUUID(), amount);
        player.sendSystemMessage(Component.translatable("reward.village-quest.earned", snapshotSummary(snapshot)).withStyle(ChatFormatting.GOLD), false);
        // Persist after the enclosing quest completion has published its progress and base rewards.
        if (!items.isEmpty()) scheduleQuestDelivery(player,pending,pending.size()-items.size());
    }
    public static void claimChoice(ServerLevel world, ServerPlayer player, String instance) {
        if (instance == null || instance.isEmpty()) return;
        openEarned(world,player,instance);
    }
    public static int claim(ServerLevel world, ServerPlayer player) {
        int delivered = deliverPending(world, player); openEarned(world, player); return delivered;
    }
    public static int deliverItems(ServerLevel world,ServerPlayer player) {return deliverPending(world,player);}
    private static int deliverPending(ServerLevel world, ServerPlayer player) {
        return deliverPending(world,player,true).delivered();
    }

    public record QueuedDelivery(ItemStack stack, int delivered) {}

    /** Deliver and report the current quest's claims. A negative limit selects the whole queue. */
    public static List<QueuedDelivery> deliverQuestItems(ServerLevel world,ServerPlayer player,int recentClaims) {
        var claims = state(world, player.getUUID()).pending();
        if (claims.isEmpty() || recentClaims == 0) return List.of();
        int first = recentClaims < 0 ? 0 : Math.max(0, claims.size() - recentClaims);
        var result = deliverPending(world,player,false,first,recentClaims<0?Integer.MAX_VALUE:claims.size());
        var rows = new ArrayList<QueuedDelivery>();
        for (int index = first; index < claims.size(); index++) {
            try {
                var stack = RewardItems.decode(world, claims.get(index));
                if (!stack.isEmpty()) rows.add(new QueuedDelivery(stack, result.deliveredAt(index)));
            } catch (RuntimeException unavailableComponent) { /* Keep opaque claims in the queue. */ }
        }
        return List.copyOf(rows);
    }

    public static List<ItemStack> queuedItems(ServerLevel world,ServerPlayer player) {
        var result=new ArrayList<ItemStack>();
        for(var raw:state(world,player.getUUID()).pending()) {
            try { result.add(RewardItems.decode(world,raw)); }
            catch(RuntimeException unavailableComponent) { /* Retain the untouched entry for later decoding. */ }
        }
        return List.copyOf(result);
    }

    private static RewardItemDelivery.Result deliverPending(ServerLevel world, ServerPlayer player,boolean announce) {
        return deliverPending(world,player,announce,0,Integer.MAX_VALUE);
    }

    private static RewardItemDelivery.Result deliverPending(ServerLevel world,ServerPlayer player,boolean announce,int first,int end) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,player.getUUID())) return RewardItemDelivery.HELD;
        if (!player.isAlive() || player.isSpectator()) return RewardItemDelivery.HELD;
        var state = state(world, player.getUUID()); if (!state.writable()) return RewardItemDelivery.HELD;
        if (state.pending().isEmpty()) return RewardItemDelivery.NONE;
        if (!de.quest.shrine.OrdinaryDeliveryInventory.recover(player)
                || de.quest.kingdom.KingdomMarketTransferService.inventoryAwaitingRecovery(player)) {
            player.sendSystemMessage(Component.translatable("reward.village-quest.delivery_held"), false);
            return RewardItemDelivery.HELD;
        }
        var quests = QuestState.get(world.getServer());
        var shard = de.quest.registry.ModItems.MAGIC_SHARD;
        int shardsBefore = shard == null ? 0 : de.quest.quest.daily.DailyQuestService.countInventoryItem(player, shard);
        var result = RewardItemDelivery.deliver(player, quests,first,end,
                count -> de.quest.quest.special.ShardRelicQuestService.onTrackedItemPickup(world, player,
                        new ItemStack(net.minecraft.world.item.Items.BLAZE_ROD), count));
        if (result.delivered() > 0 && shard != null) {
            de.quest.questmaster.QuestMasterProgressionService.onMagicShardCountChanged(world, player, shardsBefore,
                    de.quest.quest.daily.DailyQuestService.countInventoryItem(player, shard));
        }
        int waiting = state.pending().size();
        if (result.held()) {
            de.quest.VillageQuest.LOGGER.warn("Reward delivery awaiting recovery for {}", player.getUUID());
            player.sendSystemMessage(Component.translatable("reward.village-quest.delivery_held"), false);
        } else if (announce && waiting > 0) {
            player.sendSystemMessage(Component.translatable("reward.village-quest.pending", waiting)
                    .withStyle(style -> style.withColor(ChatFormatting.YELLOW)
                            .withClickEvent(new ClickEvent.RunCommand("/vq rewards claim"))), false);
        }
        return result;
    }
    public static void firstBonus(ServerLevel world, ServerPlayer player, String key) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,player.getUUID())) return;
        var state = state(world, player.getUUID());
        if (state.first(key)) { CurrencyService.addBalance(world, player.getUUID(), 8); QuestState.get(world.getServer()).setDirty();
            player.sendSystemMessage(Component.translatable("reward.village-quest.first_bonus", CurrencyService.formatBalance(8)), false); }
    }
    /** Prepare before payment; debit and pending entitlement share the owning QuestState document.
     * Delivery starts only after the paid entitlement is installed. No post-delivery refund. */
    public static boolean enqueuePurchase(ServerLevel world,ServerPlayer player,List<ItemStack> items,long price) {
        if(world==null || player==null || price<0 || !world.getServer().isSameThread()) return false;
        if(items==null || items.isEmpty()) return false;
        for(var item:items) if(item==null || item.isEmpty()) return false;
        if(de.quest.shrine.VillageIntroRequestService.blocksActions(world,player.getUUID())) return false;
        var state=state(world,player.getUUID());
        if(!state.writable() || !state.canEnqueue(items.size())) return false;
        net.minecraft.nbt.ListTag pending;
        try {
            var encoded=RewardItems.encode(world,items);
            if(encoded.size()!=items.size() || !state.canEnqueue(encoded.size())) return false;
            pending=state.pending();
            for(var item:encoded) pending.add(item.copy());
        } catch(RuntimeException invalidGoods) {
            de.quest.VillageQuest.LOGGER.warn("Cannot encode paid shop delivery",invalidGoods);
            return false;
        }
        if(!CurrencyService.removeBalance(world,player.getUUID(),price)) return false;
        state.pending(pending);
        QuestState.get(world.getServer()).setDirty();
        // The enclosing purchase can publish its associated quest/collection progress before the save.
        scheduleDelivery(player);
        return true;
    }

    public static boolean enqueue(ServerLevel world, ServerPlayer player, List<ItemStack> items) {
        if (!queueItems(world, player, items)) return false;
        deliverPending(world, player);
        return true;
    }

    /** The caller moves an existing claim into the same QuestState before attempting delivery. */
    public static boolean queueItems(ServerLevel world, ServerPlayer player, List<ItemStack> items) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world, player.getUUID())) return false;
        var state = state(world, player.getUUID());
        if (!state.writable()) return false;
        var pending = state.pending();
        var encoded = RewardItems.encode(world, items);
        if (encoded.isEmpty() || !state.canEnqueue(encoded.size())) return false;
        for (var item : encoded) pending.add(item.copy());
        state.pending(pending);
        QuestState.get(world.getServer()).setDirty();
        return true;
    }

    public static boolean queueCommission(ServerLevel world, ServerPlayer player, String offerId) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world, player.getUUID())) return false;
        var state = state(world, player.getUUID());
        if (!state.writable()) return false;
        String identity = state.currentIdentity("shop");
        var saved = state.snapshot("shop", identity);
        if (!saved.getStringOr("key", "").equals("shop:" + offerId) || saved.getBooleanOr("redeemed", true)) return false;
        var pending = state.pending();
        var goods = saved.getListOrEmpty("items");
        if (goods.isEmpty() || pending.size() + goods.size() > PlayerRewardState.MAX_PENDING) return false;
        for (var item : goods) pending.add(item.copy());
        if (state.redeem("shop", identity).isEmpty()) return false;
        state.pending(pending);
        QuestState.get(world.getServer()).setDirty();
        return true;
    }
    public static List<Component> withSaved(ServerLevel world, UUID player, String slot, List<Component> lines) {
        var result = new ArrayList<>(lines);
        var state=state(world,player);
        var snapshot=state.snapshot(slot,state.currentIdentity(slot));
        if (snapshot.isEmpty() || snapshot.getBooleanOr("redeemed",true)) return List.copyOf(result);
        if (snapshot.contains("choices")) {
            // Earned choices have their own preview after turn-in.
            result.add(Component.translatable("reward.village-quest.after_turn_in"));
            return List.copyOf(result);
        }
        var items=new ArrayList<Component>();
        try {
            for (var raw:snapshot.getListOrEmpty("items")) {
                var stack=RewardItems.decode(world,raw);
                if (!stack.isEmpty()) items.add(StoryRewardService.itemPreview(stack));
            }
        } catch (RuntimeException unavailable) {
            result.add(Component.translatable("reward.village-quest.extra",snapshotSummary(snapshot)));
            return List.copyOf(result);
        }
        long currency=snapshot.getLongOr("currency",0);
        if (currency>0) result.add(StoryRewardService.text("preview",CurrencyService.formatBalance(currency)));
        result.addAll(items);
        if (currency==0 && items.isEmpty() && !snapshotSummary(snapshot).getString().isBlank())
            result.add(Component.translatable("reward.village-quest.extra",snapshotSummary(snapshot)));
        return List.copyOf(result);
    }
    public static Component joinLines(List<Component> lines) {
        var result = Component.empty(); boolean first = true;
        for (var line : lines) { if (!first) result.append("\n"); result.append(line); first = false; } return result;
    }
    public static List<Component> describe(VanillaRewardRegistry.Option option) {
        List<Component> lines = new ArrayList<>();
        if (option.currency() > 0) lines.add(CurrencyService.formatBalance(option.currency()));
        for (var goods : option.goods()) {
            String key = goods.potion().isEmpty() ? (goods.item().equals("glass") || goods.item().equals("lantern") || goods.item().equals("rail") || goods.item().equals("powered_rail") || goods.item().equals("bookshelf") ? "block" : "item") + ".minecraft." + goods.item()
                    : "item.minecraft.potion.effect." + (goods.potion().contains("healing") ? "healing" : "fire_resistance");
            MutableComponent line = Component.literal(goods.count() + " × ").append(Component.translatable(key));
            if (!goods.potion().isEmpty()) line.append(Component.literal(goods.potion().equals("strong_healing") ? " II" : " (8:00)"));
            lines.add(line);
            for (var enchantment : new TreeMap<>(goods.enchantments()).entrySet()) lines.add(Component.translatable("enchantment.minecraft." + enchantment.getKey()).append(" ").append(Component.translatable("enchantment.level." + enchantment.getValue())));
        }
        return List.copyOf(lines);
    }
    public static Component summary(VanillaRewardRegistry.Option option) {
        var result = Component.empty(); for (var line : describe(option)) { if (!result.getString().isEmpty()) result.append(", "); result.append(line); } return result;
    }
    public static Component savedSummary(ServerLevel world, UUID player, String slot, String identity) {
        var snapshot = state(world, player).snapshot(slot, identity);
        return snapshot.isEmpty() || snapshot.getBooleanOr("redeemed", true) ? Component.empty() : snapshot.contains("choices") ? Component.translatable("reward.village-quest.after_turn_in") : Component.translatable("reward.village-quest.extra", snapshotSummary(snapshot));
    }
    private static Component snapshotSummary(CompoundTag snapshot) {
        var raw = snapshot.get("summaryComponent");
        return raw == null ? Component.literal(snapshot.getStringOr("summary", "")) : ComponentSerialization.CODEC.parse(NbtOps.INSTANCE, raw).result().orElse(Component.empty());
    }
    public static void completeCurrent(ServerLevel world, ServerPlayer player, String slot) {
        complete(world, player, slot, state(world, player.getUUID()).currentIdentity(slot));
    }
    private VanillaRewardService() { }
}
