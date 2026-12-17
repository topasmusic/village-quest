package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.reward.StoryReward;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** Recognizes the pre-existing personal and shared completion records. */
public final class StoryRewardEvidence {
    private StoryRewardEvidence() {}

    public static String proof(ServerLevel world, UUID actor, PlayerQuestData data, StoryReward reward) {
        var state = LivingKingdomsState.get(world.getServer());
        return switch (reward) {
            case RECEPTION_BELL -> specialist(state, data, KingdomPersonRegistry.Role.NELA);
            case MASTER_BUILDER_HAMMER -> specialist(state, data, KingdomPersonRegistry.Role.BERA);
            case TRADER_BOOK -> specialist(state, data, KingdomPersonRegistry.Role.TARIN);
            case COMPACT_CROWN, FOUNDING_CHARTER -> realmProof(state, data);
            case CONCORD_WAYSTONE -> project(world, state, actor, KingdomProjects.Kind.ROAD);
            case KINGDOM_CHRONICLE -> project(world, state, actor, KingdomProjects.Kind.KNOWLEDGE);
            case ROYAL_SUPPLY_CHEST -> project(world, state, actor, KingdomProjects.Kind.SUPPLY);
            case PEACE_BANNER -> project(world, state, actor, KingdomProjects.Kind.PEACE);
            case MERCHANT_SIGN -> VillageMarketStoryService.rewardProof(state, data);
            case HISTORIC_GUILD_SIGN -> noticeProof(data);
            case COURIER_PAY -> roadProof(data);
            case RAIN_PROVISIONS -> supplyProof(data);
            case MASONS_PLAQUE -> masonsProof(data);
            case FRAMED_RUIN_DRAWING -> drawingProof(data);
            case PEACE_CHARTER -> state.crises().loyaltyReward(actor);
            default -> "";
        };
    }

    private static String specialist(LivingKingdomsState state, PlayerQuestData data, KingdomPersonRegistry.Role role) {
        return LivingWorldStories.rewardProof(state.people(), data, role);
    }

    private static String realmProof(LivingKingdomsState state, PlayerQuestData data) {
        var saved = CrownCompactsRewards.earnedRealm(data);
        if (saved == null && data.hasStoryCompleted(CrownCompactsProgress.ARC.id())) saved = CrownCompactsProgress.kingdom(data);
        return saved != null && state.compacts().kingdom(saved).filter(CrownCompacts.Realm::crowned).isPresent()
                ? saved.toString() : "";
    }

    private static String project(ServerLevel world, LivingKingdomsState state, UUID actor, KingdomProjects.Kind kind) {
        var realm = QuestState.get(world.getServer()).kingdomProjects().rewardRealm(state, actor, kind);
        return realm == null ? "" : realm.toString();
    }

    static String noticeProof(PlayerQuestData data) {
        var story = NoticePostStory.read(data);
        return story != null && story.complete() ? story.village().toString() : "";
    }

    static String roadProof(PlayerQuestData data) {
        var story = RegionalRoadStory.read(data);
        return story != null && switch (story.stage()) {
            case DONE_REPORT, DONE_FREIGHT, HEARD_REPORT, HEARD_FREIGHT -> true;
            default -> false;
        } ? story.route().toString() : "";
    }

    static String supplyProof(PlayerQuestData data) {
        var story = RegionalSupplyStory.read(data);
        return story != null && story.outcome() != RegionalSupplyStory.Outcome.OPEN ? story.route().toString() : "";
    }

    static String masonsProof(PlayerQuestData data) {
        var story = RegionalMasonsStory.read(data);
        return story != null && story.stage() == RegionalMasonsStory.Stage.HEARD ? story.target().toString() : "";
    }

    static String drawingProof(PlayerQuestData data) {
        var story = InnDrawingProgress.read(data);
        return story != null && story.stage() == InnDrawingProgress.Stage.COMPLETE && story.observations() == 3
                ? story.id().toString() : "";
    }

    public static void decorate(ServerPlayer player, StoryReward reward, String proof, ItemStack stack) {
        if (reward != StoryReward.COMPACT_CROWN && reward != StoryReward.FOUNDING_CHARTER
                && reward != StoryReward.CONCORD_WAYSTONE && reward != StoryReward.KINGDOM_CHRONICLE
                && reward != StoryReward.ROYAL_SUPPLY_CHEST && reward != StoryReward.PEACE_BANNER) return;
        var state = LivingKingdomsState.get(player.level().getServer());
        UUID id = parse(proof);
        var realm = id == null ? null : state.compacts().kingdom(id).orElse(null);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString("compactRealm", proof);
            if (realm != null) {
                tag.putString("compactEmblem", realm.emblem().name());
                realm.event(CrownCompacts.Milestone.CHARTER).ifPresent(event -> tag.putString("foundingEvent", event.toString()));
            }
        });
    }

    public static int oldCharterSlot(ServerPlayer actor, String proof) {
        UUID id = parse(proof);
        if (id == null) return -1;
        var realm = LivingKingdomsState.get(actor.level().getServer()).compacts().kingdom(id).orElse(null);
        if (realm == null) return -1;
        var event = realm.event(CrownCompacts.Milestone.CHARTER).orElse(null);
        if (event == null) return -1;
        var inventory = actor.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(Items.PAPER) && stack.getCount() == 1 && matchesOldCharter(
                    stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(), actor.getUUID(), id, event))
                return slot;
        }
        return -1;
    }

    static boolean matchesOldCharter(CompoundTag tag, UUID actor, UUID realm, UUID event) {
        return realm.toString().equals(tag.getStringOr("compactRealm", ""))
                && event.toString().equals(tag.getStringOr("foundingEvent", ""))
                && (actor + "/compacts." + realm + ".charter").equals(tag.getStringOr("villageQuestKeepsake", ""));
    }

    public static UUID parse(String id) {
        try { return UUID.fromString(id); }
        catch (IllegalArgumentException invalid) { return null; }
    }
}
