package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import de.quest.village.VillageLifeState;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

final class VillageMarketStoryTest {
    @Test
    void anOpenLegacyStoryFinishesOnlyWhenItsMarketHasACertifiedTradingPlace() {
        var original = KingdomMarketPlacesTest.state(0);
        var village = KingdomMarketPlacesTest.TOWN;
        var anchor = KingdomMarketPlacesTest.ANCHOR;
        assertTrue(original.marketStory().start(village));
        var state = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(original));
        assertEquals(KingdomMarketPlaces.Result.NO_EVIDENCE, KingdomMarketPlacesTest.assign(state, 0, 0));
        state.anchors().observe(anchor, 0, KingdomMarketPlacesTest.report(), 10);
        assertTrue(state.marketStory().open(village));
        assertEquals(KingdomMarketPlaces.Result.APPLIED, KingdomMarketPlacesTest.assign(state, 0, 10));
        assertEquals(VillageMarketStory.Outcome.MARKET, state.marketStory().get(village).outcome());
        assertEquals(anchor, state.marketStory().get(village).proof());
    }

    @Test
    void aVillageKeepsTheFirstOutcomeAcrossReload() {
        var state = KingdomMarketPlacesTest.state(0);
        var village = KingdomMarketPlacesTest.TOWN;
        var anchor = KingdomMarketPlacesTest.ANCHOR;
        assertNull(state.marketStory().get(village));
        assertTrue(state.marketStory().start(village));
        assertFalse(state.marketStory().start(village));
        assertEquals(KingdomMarketPlaces.Result.APPLIED, KingdomMarketPlacesTest.assign(state, 0, 0));
        assertFalse(state.marketStory().open(village));

        var loaded = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
        assertEquals(new VillageMarketStory.Episode(VillageMarketStory.Outcome.MARKET, anchor, null, null),
                loaded.marketStory().get(village));
        assertFalse(loaded.marketStory().completeMarket(village, 0));
    }

    @Test
    void aPendingEpisodeSurvivesReloadAndFutureStateStaysOpaque() {
        var state = new LivingKingdomsState();
        var village = town(state);
        assertTrue(state.marketStory().start(village));
        var loaded = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
        assertTrue(loaded.marketStory().open(village));
        CompoundTag future = new CompoundTag();
        future.putInt("schema", 99);
        var saved = LivingKingdomsState.toNbt(loaded);
        saved.put("marketStory", future);
        var opaque = LivingKingdomsState.fromNbt(saved);
        assertFalse(opaque.marketStory().start(village));
        assertEquals(future, LivingKingdomsState.toNbt(opaque).get("marketStory"));
    }

    @Test
    void personalDeliveryMarkersAreIndependentByRolePlayerAndVillage() {
        var village = UUID.randomUUID();
        var first = new PlayerQuestData();
        var second = new PlayerQuestData();
        VillageMarketStoryService.remember(first, village, KingdomPersonRegistry.Role.INNKEEPER.ordinal());
        assertTrue(VillageMarketStoryService.heard(first, village, KingdomPersonRegistry.Role.INNKEEPER.ordinal()));
        assertFalse(VillageMarketStoryService.heard(first, village, KingdomPersonRegistry.Role.LEADER.ordinal()));
        assertFalse(VillageMarketStoryService.heard(first, UUID.randomUUID(), KingdomPersonRegistry.Role.INNKEEPER.ordinal()));
        assertFalse(VillageMarketStoryService.heard(second, village, KingdomPersonRegistry.Role.INNKEEPER.ordinal()));
    }

    @Test
    void aSavedStandClosesAnOpenStoryWhenFreshlyCertified() {
        var state = KingdomMarketPlacesTest.state(0);
        var village = KingdomMarketPlacesTest.TOWN;
        var anchor = KingdomMarketPlacesTest.ANCHOR;
        assertEquals(KingdomMarketPlaces.Result.APPLIED, KingdomMarketPlacesTest.assign(state, 0, 0));
        assertTrue(state.marketStory().start(village));
        var loaded = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
        assertFalse(loaded.marketStory().completeMarket(village, 0));
        loaded.anchors().observe(anchor, 0, KingdomMarketPlacesTest.report(), 10);
        assertEquals(anchor, loaded.marketStory().get(village).proof());
    }

    @Test
    void aLegacySupplyOutcomeRetainsItsCargoAndIsNeverOverwrittenByConstruction() {
        var state = KingdomMarketPlacesTest.state(0);
        var village = KingdomMarketPlacesTest.TOWN;
        var contract = UUID.randomUUID();
        var route = UUID.randomUUID();
        var episode = new CompoundTag();
        episode.putString("village", village.toString());
        episode.putString("outcome", "SUPPLY");
        episode.putString("proof", contract.toString());
        episode.putString("route", route.toString());
        episode.putString("cargo", "minecraft:wheat");
        var rows = new ListTag();
        rows.add(episode);
        var legacy = new CompoundTag();
        legacy.putInt("schema", 1);
        legacy.put("episodes", rows);
        var saved = LivingKingdomsState.toNbt(state);
        saved.put("marketStory", legacy);
        var loaded = LivingKingdomsState.fromNbt(saved);
        loaded.anchors().observe(KingdomMarketPlacesTest.ANCHOR, 0, KingdomMarketPlacesTest.report(), 10);
        assertEquals(KingdomMarketPlaces.Result.APPLIED, KingdomMarketPlacesTest.assign(loaded, 0, 10));
        assertEquals(new VillageMarketStory.Episode(VillageMarketStory.Outcome.SUPPLY, contract, route, "minecraft:wheat"),
                loaded.marketStory().get(village));
        assertEquals(legacy, LivingKingdomsState.toNbt(loaded).get("marketStory"));
    }

    private static UUID town(LivingKingdomsState state) {
        var id = UUID.randomUUID();
        state.registerCustom(id, UUID.randomUUID(), VillageLifeState.VillageKey.overworld(0, 0),
                new BlockPos(0, 64, 0), "Market town").orElseThrow();
        return id;
    }
}
