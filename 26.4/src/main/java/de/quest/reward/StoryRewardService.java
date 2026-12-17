package de.quest.reward;

import de.quest.VillageQuest;
import de.quest.data.PersonalResetReceipts;
import de.quest.data.PersonalResetService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.economy.CurrencyService;
import de.quest.ferry.FerryRuneAdventure;
import de.quest.ferry.PhaseBAdventure;
import de.quest.kingdom.StoryRewardEvidence;
import de.quest.network.Payloads.JournalActionPayload;
import de.quest.network.StoryRewardOverviewPayload;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.registry.ModItems;
import de.quest.shrine.VillageIntroRequestService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** Server-owned entitlements and delivery. Item receipts live in the same player save as the inventory. */
public final class StoryRewardService {
    private static final String ENTITLEMENTS = PersonalResetReceipts.PREFIX + "story_reward.";
    private static final String RELIC_OWNER = "villageQuestRelicOwner";
    private static final String TROPHY_OWNER = "villageQuestTrophyOwner";
    private static final class Attachments {
        static final AttachmentType<CompoundTag> PLAYER = AttachmentRegistry.create(
                Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "story_rewards"),
                builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());
    }

    private StoryRewardService() {}

    public static MutableComponent text(String key, Object... args) {
        return Component.translatable("quest.village-quest.reward." + key, args);
    }

    public static void register() {
        var persistentDocument = Attachments.PLAYER;
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var player : server.getPlayerList().getPlayers()) {
                if (Math.floorMod(server.getTickCount() + player.getId(), 100) == 0) capture(player, true);
            }
        });
        StoryRewardItems.register();
    }

    public static boolean canAct(ServerPlayer player) {
        if (player == null || player.isSpectator() || !player.isAlive() || player.isRemoved()) return false;
        var world = player.level();
        return world.getServer().isSameThread() && !PersonalResetService.blocksActions(world, player.getUUID())
                && !VillageIntroRequestService.blocksActions(world, player.getUUID())
                && QuestState.get(world.getServer()).getPlayerData(player.getUUID()).storyLanesWritable();
    }

    public static void capture(ServerPlayer player, boolean announce) {
        if (!canAct(player)) return;
        var world = player.level();
        var state = QuestState.get(world.getServer());
        var data = state.getPlayerData(player.getUUID());
        for (var reward : StoryReward.values()) {
            if (!proof(data, reward).isEmpty()) continue;
            if (!earn(data, reward, evidence(player, data, reward))) continue;
            state.setDirty();
            if (announce) player.sendSystemMessage(text("earned", reward.label()).append(" ").append(claimLink()));
        }
    }

    private static String evidence(ServerPlayer player, PlayerQuestData data, StoryReward reward) {
        return switch (reward) {
                case THREE_SHORES_SEAL -> FerryRuneAdventure.earnedTreasure(data) ? "ferry" : "";
                case HISTORICAL_SHORE_MAP -> FerryRuneAdventure.earnedCountermap(data) ? "countermap" : "";
                case LAST_KINGS_CREST, ROYAL_RECORD -> PhaseBAdventure.royalReportFiled(data)
                        ? PhaseBAdventure.reward(data, reward) : "";
                case LAST_WATCH_LANTERN, WATCH_BANNER, CARGO_MARK, CARGO_PAY, MASTERPIECE, FORGE_MASTER_PLAQUE ->
                        PhaseBAdventure.reward(data, reward);
                case HALL_STANDARD -> PersonalResetReceipts.has(data, de.quest.hall.HallGallery.COMPLETION_RECEIPT)
                        ? "collection_1" : "";
                default -> StoryRewardEvidence.proof(player.level(), player.getUUID(), data, reward);
        };
    }

    /** The caller has just completed this quest. Older completion evidence never creates the new coin bonus. */
    public static void recordCompletionBonus(PlayerQuestData data, StoryReward bonus) {
        if (bonus == StoryReward.MASTER_WORK_PAY || bonus == StoryReward.RAIN_PROVISIONS_PAY)
            earn(data, bonus, bonus.id());
    }

    /** Deliver only the rewards from this turn-in. The existing journal remains the fallback. */
    public static void awardAtTurnIn(ServerPlayer player, StoryReward... rewards) {
        if (!canAct(player)) return;
        var state = QuestState.get(player.level().getServer());
        var data = state.getPlayerData(player.getUUID());
        var rows = new ArrayList<StoryRewardOverviewPayload.RewardRow>();
        var lines = new ArrayList<Component>();
        var pending = pending(player);
        boolean receivedReward = false;
        for (var reward : rewards) {
            if (earn(data, reward, evidence(player, data, reward))) state.setDirty();
            else if (!pending.contains(reward)) continue;
            var before = document(player);
            boolean received = deliver(player, reward);
            receivedReward |= received;
            if (reward.kind() == StoryReward.Kind.MONEY) {
                lines.add(received ? text("delivered_direct", CurrencyService.formatBalance(amount(reward)))
                        : text("pending_direct", reward.label()).append(" ").append(claimLink()));
            } else {
                var actual = itemDeliveryRows(player, reward, before, received);
                rows.addAll(actual);
                receivedReward |= actual.stream().anyMatch(StoryRewardOverviewPayload.RewardRow::delivered);
                if (!received) player.sendSystemMessage(text("pending_direct", reward.label()).append(" ").append(claimLink()));
            }
        }
        if (!rows.isEmpty() || !lines.isEmpty()) {
            present(player, text("quest_complete", rewards[0].label()), lines, rows, receivedReward);
            de.quest.quest.QuestBookHelper.refreshQuestBook(player.level(), player);
        }
    }

    /** An event with a verified recipient records its own entitlement, including for offline participants. */
    public static void awardProjectCompletion(net.minecraft.server.MinecraftServer server, UUID recipient,
                                              StoryReward reward, UUID realm) {
        if (!server.isSameThread()) return;
        var state = QuestState.get(server);
        var data = state.getPlayerData(recipient);
        if (!earn(data, reward, realm.toString())) return;
        state.setDirty();
        var player = server.getPlayerList().getPlayer(recipient);
        if (!canAct(player)) return;
        boolean received = deliver(player, reward);
        var rows = items(reward).stream()
                .map(item -> rewardRow(item, Component.empty(), received)).toList();
        present(player, text("quest_complete", reward.label()), List.of(), rows, received);
        de.quest.quest.QuestBookHelper.refreshQuestBook(player.level(), player);
    }

    public static Component preview(StoryReward reward) {
        var item=ModItems.storyReward(reward);
        return item==null ? text("preview", reward.label()) : itemPreview(new ItemStack(item));
    }

    public static List<Component> previewRows(StoryReward reward) {
        return reward.kind() == StoryReward.Kind.MONEY
                ? List.of(currencyPreview(amount(reward)))
                : previewItems(reward).stream().map(StoryRewardService::itemPreview).toList();
    }

    private static Component currencyPreview(long amount) {
        var icon = new ItemStack(amount >= CurrencyService.CROWN ? ModItems.CROWN : ModItems.SILVERMARK);
        return text("preview",CurrencyService.formatBalance(amount))
                .withStyle(style -> style.withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowItem(
                        net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(icon))));
    }

    public static List<ItemStack> previewItems(StoryReward reward) {
        if (reward.kind()==StoryReward.Kind.MONEY
                || reward.kind()!=StoryReward.Kind.FOOD && ModItems.storyReward(reward)==null) return List.of();
        return items(reward);
    }

    public static Component itemPreview(ItemStack stack) {
        return text("preview_item",stack.getCount(),stack.getHoverName())
                .withStyle(style -> style.withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowItem(
                        net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(stack))));
    }

    public static List<de.quest.network.JournalArchivePayload.Entry> archive(ServerLevel world,ServerPlayer player,PlayerQuestData data) {
        var rows=new ArrayList<de.quest.network.JournalArchivePayload.Entry>();
        for (var reward:StoryReward.values()) {
            String quest=switch (reward) {
                case MERCHANT_SIGN -> "market_place";
                case HISTORIC_GUILD_SIGN -> "notice_post_story";
                case COURIER_PAY -> "regional_road";
                case RAIN_PROVISIONS -> "regional_supply";
                case MASONS_PLAQUE -> "regional_masons";
                case FRAMED_RUIN_DRAWING -> "inn_drawing";
                case PEACE_CHARTER -> "promise";
                default -> "";
            };
            if (quest.isEmpty() || proof(data,reward).isEmpty()
                    && StoryRewardEvidence.proof(world,player.getUUID(),data,reward).isEmpty()) continue;
            String key=switch (reward) {
                case MERCHANT_SIGN -> "message.village-quest.market_story.title";
                case FRAMED_RUIN_DRAWING -> "quest.village-quest.inn_drawing.title_complete";
                case PEACE_CHARTER -> "message.village-quest.promise.title";
                default -> "message.village-quest."+quest+".title";
            };
            rows.add(new de.quest.network.JournalArchivePayload.Entry("special:"+quest,Component.translatable(key)));
        }
        return List.copyOf(rows);
    }

    static boolean earn(PlayerQuestData data, StoryReward reward, String evidence) {
        if (!data.storyLanesWritable() || evidence.isEmpty() || !proof(data, reward).isEmpty()) return false;
        data.setTradeRouteString(ENTITLEMENTS + reward.id(), evidence);
        return true;
    }

    static String proof(PlayerQuestData data, StoryReward reward) {
        return data.getTradeRouteString(ENTITLEMENTS + reward.id());
    }

    public static int claim(ServerPlayer player) {
        return claim(player,false);
    }

    public static int claim(ServerPlayer player,boolean includeQueued) {
        if (!canAct(player)) return 0;
        capture(player, false);
        var pending = pending(player);
        var queued = includeQueued ? VanillaRewardService.queuedItems(player.level(),player) : List.<ItemStack>of();
        var banner = de.quest.kingdom.CrownCompactsRewards.pendingBanner(player);
        var maps=de.quest.ferry.FerryPlacement.pendingMaps(player);
        int mapsDelivered=maps.isEmpty()?0:de.quest.ferry.FerryPlacement.claimMaps(player);
        if (pending.isEmpty() && queued.isEmpty() && banner.isEmpty()) {
            if (!maps.isEmpty()) return mapsDelivered;
            if (includeQueued && !VanillaRewardService.state(player.level(),player.getUUID()).earned().isEmpty())
                return VanillaRewardService.claim(player.level(),player);
            player.sendSystemMessage(text("empty"));
            return 0;
        }
        var queuedDelivery = queued.isEmpty() ? List.<VanillaRewardService.QueuedDelivery>of()
                : VanillaRewardService.deliverQuestItems(player.level(),player,-1);
        int delivered = mapsDelivered + queuedDelivery.stream().mapToInt(VanillaRewardService.QueuedDelivery::delivered).sum();
        var result=new ArrayList<StoryRewardOverviewPayload.RewardRow>();
        for (var reward : pending) {
            var before = document(player);
            boolean received=deliver(player,reward);
            if (received) delivered++;
            if (reward.kind()==StoryReward.Kind.MONEY) {
                result.add(new StoryRewardOverviewPayload.RewardRow(ItemStack.EMPTY,CurrencyService.formatBalance(amount(reward)),
                        text(received?"money_received":"money_pending"),received));
                continue;
            }
            result.addAll(itemDeliveryRows(player, reward, before, received));
        }
        if (!banner.isEmpty()) {
            var acknowledgement = de.quest.kingdom.CrownCompactsRewards.claimPendingBanner(player);
            boolean received = acknowledgement == PersonalKeepsakeDelivery.Result.ISSUED
                    || acknowledgement == PersonalKeepsakeDelivery.Result.HELD;
            if (acknowledgement == PersonalKeepsakeDelivery.Result.ISSUED) delivered++;
            result.add(rewardRow(banner,Component.empty(),received));
        }
        if (!queued.isEmpty()) {
            // The total may exceed a single overview. Keep all unresolved items in the delivery queue.
            result.addAll(queuedRows(queuedDelivery,Component.empty()).stream().limit(Math.max(0,32-result.size())).toList());
        }
        present(player,text("title"),List.of(),result,delivered>0);
        return delivered;
    }

    private static long amount(StoryReward reward) {
        return switch (reward) {
            case CARGO_PAY, MASTER_WORK_PAY -> 2 * CurrencyService.CROWN;
            default -> CurrencyService.CROWN;
        };
    }

    private static List<ItemStack> items(StoryReward reward) {
        return reward == StoryReward.RAIN_PROVISIONS
                ? List.of(new ItemStack(Items.BREAD, 6), new ItemStack(Items.COOKED_MUTTON, 3))
                : List.of(new ItemStack(ModItems.storyReward(reward)));
    }

    public static List<StoryRewardOverviewPayload.RewardRow> queuedRows(
            List<VanillaRewardService.QueuedDelivery> claims,Component use) {
        var rows = new ArrayList<StoryRewardOverviewPayload.RewardRow>();
        for (var claim : claims) {
            if (claim.delivered() > 0) rows.add(rewardRow(claim.stack().copyWithCount(claim.delivered()),use,true));
            int remaining = claim.stack().getCount() - claim.delivered();
            if (remaining > 0) rows.add(rewardRow(claim.stack().copyWithCount(remaining),use,false));
        }
        return List.copyOf(rows);
    }

    private static List<StoryRewardOverviewPayload.RewardRow> itemDeliveryRows(ServerPlayer player, StoryReward reward,
            CompoundTag before, boolean received) {
        var copies = items(reward);
        if (reward != StoryReward.RAIN_PROVISIONS) {
            if (reward.kind() != StoryReward.Kind.FOOD) {
                var data = QuestState.get(player.level().getServer()).getPlayerData(player.getUUID());
                StoryRewardEvidence.decorate(player,reward,proof(data,reward),copies.getFirst());
            }
            return copies.stream().map(item -> rewardRow(item, Component.empty(), received)).toList();
        }
        var result = new ArrayList<StoryRewardOverviewPayload.RewardRow>();
        var after = document(player);
        for (int index = 0; index < copies.size(); index++) {
            var stack = copies.get(index);
            int previous = provisionsDelivered(before,index,stack.getCount());
            int current = provisionsDelivered(after,index,stack.getCount());
            if (current > previous) result.add(rewardRow(stack.copyWithCount(current-previous),Component.empty(),true));
            if (current < stack.getCount()) result.add(rewardRow(stack.copyWithCount(stack.getCount()-current),Component.empty(),false));
        }
        return result;
    }

    public static StoryRewardOverviewPayload.RewardRow rewardRow(ItemStack item,Component use,boolean received) {
        var lore=item.get(DataComponents.LORE);
        var line=status(received).copy();
        if (!use.getString().isBlank()) line.append("\n").append(use);
        else if (lore!=null && !lore.lines().isEmpty()) line.append("\n").append(lore.lines().getFirst());
        return new StoryRewardOverviewPayload.RewardRow(item.copy(),item.getHoverName(),line,received);
    }

    private static Component status(boolean received) { return text(received?"received_short":"pending_short"); }

    public static void present(ServerPlayer player,Component title,List<Component> lines,
                               List<StoryRewardOverviewPayload.RewardRow> rows,boolean playSound) {
        if (player.connection!=null && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player,StoryRewardOverviewPayload.ID)) {
            var npc=de.quest.kingdom.QuestActionDialogs.speaker(player);
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,new StoryRewardOverviewPayload(title,lines,false,rows,
                    npc==null?Component.empty():npc.getDisplayName(),de.quest.kingdom.NpcPortrait.texture(npc)));
        } else {
            player.sendSystemMessage(title);
            for (var line:lines) player.sendSystemMessage(line);
            for (var row:rows) player.sendSystemMessage(row.name().copy().append(" · ").append(row.status()));
        }
        if (playSound && de.quest.config.ClientPreferenceService.questProgressSounds(player))
            player.level().playSound(null,player.blockPosition(),net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,
                    net.minecraft.sounds.SoundSource.PLAYERS,.48f,1.05f);
    }

    private static MutableComponent claimLink() {
        return text("claim").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent.RunCommand("/vq rewards")));
    }

    public static List<JournalActiveQuest> journal(ServerPlayer player) {
        if (!canAct(player)) return List.of();
        capture(player, false);
        var pending = pending(player);
        var queued=VanillaRewardService.state(player.level(),player.getUUID()).pending().size();
        var choices=VanillaRewardService.state(player.level(),player.getUUID()).earned().size();
        var banner = de.quest.kingdom.CrownCompactsRewards.pendingBanner(player);
        int keepsakes = banner.isEmpty() ? 0 : 1;
        var maps=de.quest.ferry.FerryPlacement.pendingMaps(player);
        if (maps.isEmpty() && pending.isEmpty() && queued==0 && choices==0 && keepsakes==0) return List.of();
        var title = text("title");
        var objective = text("count", pending.size()+queued+choices+keepsakes+maps.size());
        var details = new ArrayList<Component>();
        details.add(objective);
        var rows = new ArrayList<Component>();
        rows.addAll(maps);
        if (!banner.isEmpty()) rows.add(itemPreview(banner));
        var doc = document(player);
        for (var reward : pending) {
            if (reward == StoryReward.RAIN_PROVISIONS) {
                var supplies = previewItems(reward);
                for (int i=0;i<supplies.size();i++) {
                    var item = supplies.get(i);
                    int remaining = item.getCount() - provisionsDelivered(doc,i,item.getCount());
                    if (remaining > 0) rows.add(itemPreview(item.copyWithCount(remaining)));
                }
            } else rows.addAll(previewRows(reward));
        }
        VanillaRewardService.queuedItems(player.level(),player).stream()
                .filter(stack->!stack.isEmpty()).map(StoryRewardService::itemPreview).forEach(rows::add);
        details.addAll(rows.stream().limit(63).toList());
        return List.of(new JournalActiveQuest(new TrackerEntry("special:story_rewards", "special", title, objective),
                details, JournalActionPayload.ACTION_STORY_REWARDS));
    }

    private static List<StoryReward> pending(ServerPlayer player) {
        var data = QuestState.get(player.level().getServer()).getPlayerData(player.getUUID());
        var doc = document(player);
        var result = new ArrayList<StoryReward>();
        for (var reward : StoryReward.values()) {
            if (!proof(data, reward).isEmpty() && (reward.kind() == StoryReward.Kind.MONEY
                    ? !PersonalResetReceipts.has(data, paidKey(reward)) : !delivered(doc, reward))) result.add(reward);
        }
        return result;
    }

    private static boolean deliver(ServerPlayer player, StoryReward reward) {
        var world = player.level();
        var state = QuestState.get(world.getServer());
        var data = state.getPlayerData(player.getUUID());
        var evidence = proof(data, reward);
        if (evidence.isEmpty()) return false;
        if (reward.kind() == StoryReward.Kind.MONEY) {
            long amount = amount(reward);
            if (data.marketWallet().readOnly() || data.marketWallet().marker().filter(marker -> switch (marker.stage()) {
                case BEFORE, AFTER -> true;
                default -> false;
            }).isPresent() || PersonalResetReceipts.has(data, paidKey(reward))
                    || data.getCurrencyBalance() > Long.MAX_VALUE - amount) return false;
            CurrencyService.addBalance(world, player.getUUID(), amount);
            PersonalResetReceipts.record(data, paidKey(reward));
            state.setDirty();
            return true;
        }
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)) return false;
        var doc = document(player);
        if (delivered(doc, reward)) return false;
        var items = items(reward);
        var inventory = player.getInventory();
        if (reward == StoryReward.RAIN_PROVISIONS) return deliverProvisions(player,items,doc);
        int old = reward == StoryReward.FOUNDING_CHARTER ? StoryRewardEvidence.oldCharterSlot(player, evidence) : -1;
        // Reserve a complete postimage before altering inventory. Delivery never drops items into the world.
        var slots = deliverySlots(items.size(), old, slot -> inventory.getItem(slot).isEmpty());
        if (slots.isEmpty()) return false;
        if (items.size() == 1) {
            var stack = items.getFirst();
            StoryRewardEvidence.decorate(player, reward, evidence, stack);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(TROPHY_OWNER, player.getUUID().toString()));
            if (reward.boundRelic()) CustomData.update(DataComponents.CUSTOM_DATA, stack,
                    tag -> tag.putString(RELIC_OWNER, player.getUUID().toString()));
        }
        var after = markDelivered(doc, reward);
        for (int i = 0; i < items.size(); i++) inventory.setItem(slots.get(i), items.get(i));
        inventory.setChanged();
        ((AttachmentTarget) player).setAttached(Attachments.PLAYER, after);
        return true;
    }

    static int provisionsDelivered(CompoundTag doc,int index,int total) {
        return delivered(doc,StoryReward.RAIN_PROVISIONS)?total:Math.clamp(doc.getIntOr("rain_provisions_"+index,0),0,total);
    }

    /** Inventory and these per-stack counts are serialized in the same player record. */
    private static boolean deliverProvisions(ServerPlayer player,List<ItemStack> goods,CompoundTag previous) {
        var after=previous.copy();
        var inventory=player.getInventory();
        boolean finished=true;
        for (int index=0; index<goods.size(); index++) {
            var item=goods.get(index);
            int total=item.getCount(), delivered=provisionsDelivered(previous,index,total);
            for (int slot=0; slot<36 && delivered<total; slot++) {
                var stack=inventory.getItem(slot);
                if (!stack.isEmpty() && !ItemStack.isSameItemSameComponents(stack,item)) continue;
                int count=Math.min(total-delivered,item.getMaxStackSize()-stack.getCount());
                if (count<=0) continue;
                inventory.setItem(slot,item.copyWithCount(stack.getCount()+count));
                delivered+=count;
            }
            after.putInt("rain_provisions_"+index,delivered);
            finished &= delivered==total;
        }
        inventory.setChanged();
        ((AttachmentTarget) player).setAttached(Attachments.PLAYER,
                finished?markDelivered(after,StoryReward.RAIN_PROVISIONS):after);
        return finished;
    }

    static List<Integer> deliverySlots(int count, int oldCharterSlot, java.util.function.IntPredicate empty) {
        var slots = new ArrayList<Integer>(count);
        if (oldCharterSlot >= 0) slots.add(oldCharterSlot);
        for (int slot = 0; slot < 36 && slots.size() < count; slot++)
            if (slot != oldCharterSlot && empty.test(slot)) slots.add(slot);
        return slots.size() == count ? slots : List.of();
    }

    private static String paidKey(StoryReward reward) {
        return reward == StoryReward.CARGO_PAY ? "phase_b.cargo_paid" : "story_reward_money." + reward.id();
    }

    static boolean ownsRelic(ServerPlayer player, StoryReward reward, ItemStack stack) {
        var data = QuestState.get(player.level().getServer()).getPlayerData(player.getUUID());
        return delivered(document(player), reward) && !proof(data, reward).isEmpty()
                && player.getUUID().toString().equals(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                        .copyTag().getStringOr(RELIC_OWNER, ""));
    }

    public static boolean entitled(PlayerQuestData player, StoryReward reward) {
        return !proof(player, reward).isEmpty();
    }

    public static boolean received(ServerPlayer player, StoryReward reward) {
        var data = QuestState.get(player.level().getServer()).getPlayerData(player.getUUID());
        return entitled(data, reward) && delivered(document(player), reward);
    }

    public static boolean ownsOriginalHammer(ServerPlayer player, ItemStack stack) {
        return received(player, StoryReward.MASTER_BUILDER_HAMMER)
                && player.getUUID().toString().equals(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                        .copyTag().getStringOr(TROPHY_OWNER, ""));
    }

    /** Existing permanent delivery, including legacy issue records. Creates a rendering template only. */
    public static ItemStack displayCopy(ServerPlayer player, StoryReward reward, ItemStack held) {
        var data = QuestState.get(player.level().getServer()).getPlayerData(player.getUUID());
        String earned = proof(data, reward);
        if (earned.isEmpty() || !delivered(document(player), reward)
                || reward.kind() == StoryReward.Kind.MONEY || reward.kind() == StoryReward.Kind.FOOD) return ItemStack.EMPTY;
        var model = new ItemStack(ModItems.storyReward(reward));
        StoryRewardEvidence.decorate(player, reward, earned, model);
        if (held == null) return model;
        if (!held.is(model.getItem()) || !itemRealm(model).equals(itemRealm(held))) return ItemStack.EMPTY;
        if (reward == StoryReward.MASTER_BUILDER_HAMMER
                && !de.quest.archive.GuildArchiveService.isValidOwnedStack(player.level(), player, held,
                        de.quest.archive.GuildArchiveService.ArchiveItem.MASTER_BUILDER_HAMMER)) return ItemStack.EMPTY;
        var tag = held.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        String owner = tag.getStringOr(TROPHY_OWNER, "");
        if (!owner.isEmpty() && !owner.equals(player.getUUID().toString())) return ItemStack.EMPTY;
        if (reward.boundRelic() && !ownsRelic(player, reward, held)) return ItemStack.EMPTY;
        return model;
    }

    private static CompoundTag document(ServerPlayer player) {
        var doc = ((AttachmentTarget) player).getAttached(Attachments.PLAYER);
        return doc == null ? new CompoundTag() : doc;
    }

    static boolean delivered(CompoundTag doc, StoryReward reward) {
        return doc.getBooleanOr("delivered_" + reward.id(), false);
    }

    static CompoundTag markDelivered(CompoundTag doc, StoryReward reward) {
        var after = doc.copy();
        after.putBoolean("delivered_" + reward.id(), true);
        return after;
    }

    static CompoundTag startCooldown(CompoundTag doc, StoryReward reward, long now, int ticks) {
        var after = doc.copy();
        after.putLong("ready_" + reward.id(), now + ticks);
        return after;
    }

    static long remaining(CompoundTag doc, StoryReward reward, long now) {
        return Math.max(0, doc.getLongOr("ready_" + reward.id(), 0) - now);
    }

    public static boolean cooldown(ServerPlayer player, StoryReward reward, int ticks) {
        var doc = document(player);
        long now = player.level().getServer().overworld().getGameTime();
        long remaining = remaining(doc, reward, now);
        if (remaining > 0) {
            player.sendSystemMessage(text("cooldown", reward.label(), (remaining + 19) / 20), true);
            return false;
        }
        ((AttachmentTarget) player).setAttached(Attachments.PLAYER, startCooldown(doc, reward, now, ticks));
        return true;
    }

    public static String itemRealm(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("compactRealm", "");
    }
}
