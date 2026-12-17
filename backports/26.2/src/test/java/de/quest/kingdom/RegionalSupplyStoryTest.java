package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.caravan.KingdomRouteConnections.Connection;
import de.quest.data.PlayerQuestData;
import de.quest.shrine.VillageBondType;
import de.quest.village.LivingVillageNetworkState.VillageSnapshot;
import de.quest.village.VillageCondition;
import de.quest.village.VillageNeed;
import java.util.UUID;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class RegionalSupplyStoryTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void freightRequiresTheAcceptedRouteAndActualSupplyChange() {
        var actor = UUID.randomUUID();
        var route = new Connection(actor, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "active");
        var data = new PlayerQuestData();
        RegionalSupplyStory.save(data, new RegionalSupplyStory.Case(route.id(), route.home(), route.destination(),
                VillageNeed.FORGE_FUEL_AND_ORE, 0, RegionalSupplyStory.Outcome.OPEN));
        var before = supplies(10, 1);
        assertFalse(RegionalSupplyStory.finishFreight(data, route, before, supplies(10, 2), Items.COAL));
        assertFalse(RegionalSupplyStory.finishFreight(data, route, before, supplies(30, 2), Items.BREAD));
        var parallel = new Connection(actor, UUID.randomUUID(), route.home(), route.destination(), "active");
        assertFalse(RegionalSupplyStory.finishFreight(data, parallel, before, supplies(30, 2), Items.COAL));
        assertTrue(RegionalSupplyStory.finishFreight(data, route, before, supplies(30, 2), Items.COAL));
        assertEquals(RegionalSupplyStory.Outcome.FREIGHT, RegionalSupplyStory.read(data).outcome());
        assertFalse(RegionalSupplyStory.finishNotice(data, route.destination(), before, supplies(35, 3), Items.COAL));
    }

    @Test void aLocalDeliveryDoesNotNeedAnActiveCaravanOrFabricateAReceipt() {
        var data = new PlayerQuestData();
        var target = UUID.randomUUID();
        RegionalSupplyStory.save(data, new RegionalSupplyStory.Case(UUID.randomUUID(), UUID.randomUUID(), target,
                VillageNeed.FORGE_FUEL_AND_ORE, 0, RegionalSupplyStory.Outcome.OPEN));
        assertFalse(RegionalSupplyStory.finishNotice(data, UUID.randomUUID(), supplies(10, 1), supplies(34, 2), Items.COAL));
        assertTrue(RegionalSupplyStory.finishNotice(data, target, supplies(10, 1), supplies(34, 2), Items.COAL));
        assertEquals(RegionalSupplyStory.Outcome.NOTICE, RegionalSupplyStory.read(data).outcome());
        assertNull(RegionalSupplyStory.read(new PlayerQuestData()));
    }

    private static VillageSnapshot supplies(int support, int revision) {
        return new VillageSnapshot(0, 10, 20, VillageBondType.FORGE, VillageNeed.FORGE_FUEL_AND_ORE, support,
                VillageCondition.fromSupport(support), 0, 0, 0, 0, 0, revision);
    }

    @ParameterizedTest
    @EnumSource(value = RegionalSupplyStory.Outcome.class, names = {"FREIGHT", "NOTICE"})
    void restartNeedsTheExactActorCaseAndCommittedOrdinaryTransaction(RegionalSupplyStory.Outcome outcome) {
        var actor = UUID.randomUUID();
        var transaction = UUID.randomUUID();
        var route = new Connection(actor, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "active");
        var open = new RegionalSupplyStory.Case(route.id(), route.home(), route.destination(),
                VillageNeed.FORGE_FUEL_AND_ORE, 0, RegionalSupplyStory.Outcome.OPEN);
        var before = new PlayerQuestData();
        RegionalSupplyStory.save(before, open);
        var network = de.quest.village.LivingVillageNetworkState.TYPE.constructor().get();
        assertFalse(RegionalSupplyStory.restore(before, actor, network.shortageReceipt(actor)));
        var quests = de.quest.data.QuestState.TYPE.constructor().get();
        var completed = quests.getPlayerData(actor);
        RegionalSupplyStory.save(completed, open);
        boolean finished = outcome == RegionalSupplyStory.Outcome.FREIGHT
                ? RegionalSupplyStory.finishFreight(completed, route, supplies(10, 1), supplies(30, 2), Items.COAL)
                : RegionalSupplyStory.finishNotice(completed, route.destination(), supplies(10, 1), supplies(30, 2), Items.COAL);
        assertTrue(finished);
        network.rememberShortageReceipt(actor, "legacy");
        RegionalSupplyStory.rememberReceipt(network, actor, completed, transaction);
        var questCodec = de.quest.data.QuestState.TYPE.codec();
        completed = questCodec.parse(net.minecraft.nbt.NbtOps.INSTANCE,
                questCodec.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, quests).getOrThrow()).getOrThrow().getPlayerData(actor);
        assertEquals(outcome, RegionalSupplyStory.read(completed).outcome());
        var encoded = de.quest.village.LivingVillageNetworkState.TYPE.codec().encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, network).getOrThrow();
        var restored = de.quest.village.LivingVillageNetworkState.TYPE.codec().parse(net.minecraft.nbt.NbtOps.INSTANCE, encoded).getOrThrow();
        String receipt = restored.shortageReceipt(actor);
        assertFalse(RegionalSupplyStory.restore(before, actor, receipt));
        before.setTradeRouteInt("guild_contracts_completed", 8);
        before.setTradeRouteInt(de.quest.shrine.VillageBondService.villageKey(0, "completions"), 8);
        assertFalse(RegionalSupplyStory.restore(before, actor, receipt));
        RegionalSupplyStory.save(completed, new RegionalSupplyStory.Case(UUID.randomUUID(), route.home(), route.destination(),
                VillageNeed.FORGE_FUEL_AND_ORE, 0, RegionalSupplyStory.Outcome.OPEN));
        assertFalse(RegionalSupplyStory.restore(completed, actor, receipt));
        RegionalSupplyStory.save(completed, open);
        assertFalse(RegionalSupplyStory.restore(completed, UUID.randomUUID(), receipt));
        assertFalse(RegionalSupplyStory.restore(completed, actor, receipt.replace(transaction.toString(), UUID.randomUUID().toString())));
        completed.setTradeRouteInt(PlayerQuestData.PROGRESS_GENERATION, 2);
        assertFalse(RegionalSupplyStory.restore(completed, actor, receipt));
        completed.setTradeRouteInt(PlayerQuestData.PROGRESS_GENERATION, 1);
        assertTrue(RegionalSupplyStory.restore(completed, actor, receipt));
        assertEquals(outcome, RegionalSupplyStory.read(completed).outcome());
        assertFalse(RegionalSupplyStory.restore(completed, actor, receipt));
    }

    @Test void unrelatedFreightAndNoticeCompletionsCannotValidateLegacyReceipts() {
        for (var outcome : new RegionalSupplyStory.Outcome[]{RegionalSupplyStory.Outcome.FREIGHT,
                RegionalSupplyStory.Outcome.NOTICE}) {
            var actor = UUID.randomUUID();
            var home = UUID.randomUUID();
            var destination = UUID.randomUUID();
            var route = UUID.randomUUID();
            var before = new PlayerQuestData();
            RegionalSupplyStory.save(before, new RegionalSupplyStory.Case(route, home, destination,
                    VillageNeed.FORGE_FUEL_AND_ORE, 0, RegionalSupplyStory.Outcome.OPEN));
            var network = de.quest.village.LivingVillageNetworkState.TYPE.constructor().get();
            network.rememberShortageReceipt(actor, route + "/" + home + "/" + destination
                    + "/FORGE_FUEL_AND_ORE/0/" + outcome + "/8/0/" + before.progressGeneration());
            before.setTradeRouteInt("guild_contracts_completed", 8);
            before.setTradeRouteInt(de.quest.shrine.VillageBondService.villageKey(0, "completions"), 9);

            assertFalse(RegionalSupplyStory.restore(before, actor, network.shortageReceipt(actor)), outcome.name());
            assertEquals(RegionalSupplyStory.Outcome.OPEN, RegionalSupplyStory.read(before).outcome());
        }
    }
}
