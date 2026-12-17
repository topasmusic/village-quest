package de.quest.kingdom;

import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.reward.PersonalKeepsakeDelivery;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;

public final class CrownCompactsRewards {
    private static final String CLAIM = PersonalResetReceipts.PREFIX + "compacts.realm";
    private static final String SHOW_TITLE = "compacts.journal.show_title";
    private static final String TEXT = "screen.village-quest.compacts.reward.";

    private CrownCompactsRewards() {}

    public static void earn(ServerLevel world, ServerPlayer actor) {
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        var id = CrownCompactsProgress.kingdom(data);
        if (id == null || !data.hasStoryCompleted(CrownCompactsProgress.ARC.id()) || !data.getTradeRouteString(CLAIM).isEmpty()
                || LivingKingdomsState.get(world.getServer()).compacts().kingdom(id).filter(CrownCompacts.Realm::crowned).isEmpty()) return;
        data.setTradeRouteString(CLAIM, id.toString());
        quests.setDirty();
        actor.sendSystemMessage(text("earned", title()));
    }

    public static Component title() { return text("title").copy().withStyle(ChatFormatting.GOLD); }
    public static boolean earned(PlayerQuestData data) { return !data.getTradeRouteString(CLAIM).isEmpty(); }
    static UUID earnedRealm(PlayerQuestData data) { return StoryRewardEvidence.parse(data.getTradeRouteString(CLAIM)); }
    static boolean earned(PlayerQuestData data, UUID id) { return id.toString().equals(data.getTradeRouteString(CLAIM)); }

    public static de.quest.network.Payloads.JournalDistinction distinction(PlayerQuestData data) {
        if (!earned(data)) return de.quest.network.Payloads.JournalDistinction.LOCKED;
        return data.hasTradeRouteFlag(SHOW_TITLE)
                ? de.quest.network.Payloads.JournalDistinction.VISIBLE : de.quest.network.Payloads.JournalDistinction.HIDDEN;
    }

    static boolean setJournalTitle(PlayerQuestData data, boolean visible) {
        if (!earned(data) || !data.storyLanesWritable() || data.hasTradeRouteFlag(SHOW_TITLE) == visible) return false;
        data.setTradeRouteFlag(SHOW_TITLE, visible);
        return true;
    }

    public static void setJournalTitle(ServerLevel world, ServerPlayer actor, boolean visible) {
        if (!actor.isAlive() || actor.isSpectator() || !de.quest.quest.QuestBookHelper.isJournalOpen(actor.getUUID())
                || de.quest.shrine.VillageIntroRequestService.blocksActions(world, actor.getUUID())) return;
        var quests = QuestState.get(world.getServer());
        if (setJournalTitle(quests.getPlayerData(actor.getUUID()), visible)) {
            quests.setDirty();
            de.quest.quest.QuestBookHelper.refreshQuestBook(world, actor);
        }
    }

    static boolean pendingBanner(PlayerQuestData data, UUID id) {
        return earned(data,id) && PersonalKeepsakeDelivery.pending(data,"compacts." + id + ".banner");
    }

    public static ItemStack pendingBanner(ServerPlayer actor) {
        var world=actor.level();
        var data=QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var id=earnedRealm(data);
        if (id==null || !pendingBanner(data,id)) return ItemStack.EMPTY;
        var state=LivingKingdomsState.get(world.getServer());
        return state.compacts().kingdom(id).filter(CrownCompacts.Realm::crowned)
                .filter(realm->realm.members().stream().anyMatch(village->state.canManageVillage(actor.getUUID(),village)))
                .map(realm->banner(world,realm)).orElse(ItemStack.EMPTY);
    }

    public static PersonalKeepsakeDelivery.Result claimPendingBanner(ServerPlayer actor) {
        var stack=pendingBanner(actor);
        if (stack.isEmpty()) return PersonalKeepsakeDelivery.Result.ALREADY_ISSUED;
        var world=actor.level();
        var data=QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        return PersonalKeepsakeDelivery.issue(world,actor,"compacts." + earnedRealm(data) + ".banner",stack,false);
    }

    static boolean claim(ServerLevel world, ServerPlayer actor, UUID id) {
        return claim(world, actor, id, false);
    }

    public static int command(ServerPlayer actor, boolean replacement) {
        if (actor == null || !(actor.level() instanceof ServerLevel world) || !actor.isAlive() || actor.isSpectator()
                || de.quest.shrine.VillageIntroRequestService.blocksActions(world, actor.getUUID())) return 0;
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        if (!data.storyLanesWritable() || !earned(data)) return 0;
        try {
            return claim(world, actor, UUID.fromString(data.getTradeRouteString(CLAIM)), replacement) ? 1 : 0;
        } catch (IllegalArgumentException malformed) {
            return 0;
        }
    }

    private static boolean claim(ServerLevel world, ServerPlayer actor, UUID id, boolean replacement) {
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var realm = LivingKingdomsState.get(world.getServer()).compacts().kingdom(id).orElse(null);
        if (!earned(data, id) || realm == null || !realm.crowned()) return false;
        var banner = banner(world, realm);
        report(world, actor, id, "banner", banner, replacement);
        if (!replacement) de.quest.reward.StoryRewardService.awardAtTurnIn(actor,
                de.quest.reward.StoryReward.COMPACT_CROWN,de.quest.reward.StoryReward.FOUNDING_CHARTER);
        return true;
    }

    private static ItemStack banner(ServerLevel world, CrownCompacts.Realm realm) {
        var banner = previewBanner(world.registryAccess(), realm.emblem());
        decorate(banner, "banner", realm);
        return banner;
    }

    public static ItemStack previewBanner(net.minecraft.core.HolderLookup.Provider registries, CrownCompacts.Emblem emblem) {
        var base = switch (emblem) {
            case OAK -> DyeColor.GREEN;
            case RIVER -> DyeColor.BLUE;
            case HILL -> DyeColor.BROWN;
            case STAR -> DyeColor.PURPLE;
            case SHEAF -> DyeColor.YELLOW;
            case BRIDGE -> DyeColor.RED;
        };
        var pattern = switch (emblem) {
            case OAK -> BannerPatterns.FLOWER;
            case RIVER -> BannerPatterns.STRIPE_DOWNRIGHT;
            case HILL -> BannerPatterns.TRIANGLE_BOTTOM;
            case STAR -> BannerPatterns.RHOMBUS_MIDDLE;
            case SHEAF -> BannerPatterns.STRIPE_SMALL;
            case BRIDGE -> BannerPatterns.STRAIGHT_CROSS;
        };
        var banner = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(base.getName() + "_banner")));
        if (registries!=null) registries.lookupOrThrow(Registries.BANNER_PATTERN).get(pattern).ifPresent(holder ->
                banner.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers(List.of(
                        new BannerPatternLayers.Layer(holder, DyeColor.WHITE)))));
        return banner;
    }

    public static ItemStack bannerDisplay(ServerPlayer actor, ItemStack held) {
        var world = actor.level();
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        UUID realmId = earnedRealm(data);
        if (realmId == null || !earned(data, realmId)) return ItemStack.EMPTY;
        String receipt = "compacts." + realmId + ".banner";
        if (data.getTradeRouteString(de.quest.data.PersonalResetReceipts.PREFIX + "keepsake." + receipt).isEmpty())
            return ItemStack.EMPTY;
        var realm = LivingKingdomsState.get(world.getServer()).compacts().kingdom(realmId).orElse(null);
        if (realm == null || !realm.crowned()) return ItemStack.EMPTY;
        var model = banner(world, realm);
        if (held != null) {
            var tag = held.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (!held.is(model.getItem()) || !java.util.Objects.equals(held.get(DataComponents.BANNER_PATTERNS),
                    model.get(DataComponents.BANNER_PATTERNS))
                    || !(actor.getUUID() + "/" + receipt).equals(tag.getStringOr("villageQuestKeepsake", ""))
                    || !realmId.toString().equals(tag.getStringOr("compactRealm", ""))
                    || !realm.event(CrownCompacts.Milestone.CHARTER).orElseThrow().toString()
                            .equals(tag.getStringOr("foundingEvent", ""))) return ItemStack.EMPTY;
        }
        return model;
    }

    private static void decorate(ItemStack stack, String kind, CrownCompacts.Realm realm) {
        var event = realm.event(CrownCompacts.Milestone.CHARTER).orElseThrow();
        stack.set(DataComponents.CUSTOM_NAME, text(kind, realm.name()).copy().withStyle(ChatFormatting.GOLD));
        stack.set(DataComponents.LORE, new ItemLore(List.of(text("founded", realm.name(), CrownCompactsDesk.emblem(realm.emblem())))));
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString("compactRealm", realm.id().toString());
            tag.putString("foundingEvent", event.toString());
        });
    }

    private static void report(ServerLevel world, ServerPlayer actor, UUID id, String kind, ItemStack stack, boolean replacement) {
        var name = stack.getHoverName();
        var result = PersonalKeepsakeDelivery.issue(world, actor, "compacts." + id + "." + kind, stack, replacement);
        actor.sendSystemMessage(result == PersonalKeepsakeDelivery.Result.RECOVERY_REQUIRED
                ? Component.translatable("reward.village-quest.delivery_held")
                : text(result.name().toLowerCase(Locale.ROOT), name));
    }

    private static Component text(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
