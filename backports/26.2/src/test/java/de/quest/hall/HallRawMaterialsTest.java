package de.quest.hall;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HallRawMaterialsTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Identifier id(String path) {
        return Identifier.parse(path);
    }

    @Test void budgetsAreVersionedIndependentlyOfAllSixStructures() {
        var totals = List.of(2352, 480, 504, 632, 544, 608);
        var phases = List.of(List.of(336,1168,576,272), List.of(128,224,112,16), List.of(128,224,120,32),
                List.of(160,320,128,24), List.of(128,232,112,72), List.of(160,296,112,40));
        for (var kind : HallPlan.Kind.values()) {
            var old = HallPlan.finishedParts(kind);
            var plan = HallPlan.get(kind);
            assertNotEquals(old.version(), plan.version());
            assertSame(old, HallPlan.forVersion(kind, old.version()));
            assertEquals(old.work(), plan.work());
            assertEquals(old.exhibits(), plan.exhibits());
            assertEquals(old.memoryStone(), plan.memoryStone());
            assertEquals(totals.get(kind.ordinal()), plan.costs().stream()
                    .flatMap(phase -> phase.values().stream()).mapToInt(Integer::intValue).sum());
            assertEquals(phases.get(kind.ordinal()), plan.costs().stream()
                    .map(phase -> phase.values().stream().mapToInt(Integer::intValue).sum()).toList());
        }
        assertEquals(11, HallPlan.get(HallPlan.Kind.GREAT_HALL).costs().stream()
                .flatMap(phase -> phase.keySet().stream()).distinct().count());
    }

    @Test void mixedLogsShareOneLimitAndRefundTheirActualTypesAfterReload() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var site = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(), plan.version(),
                BlockPos.ZERO, Rotation.NONE);
        var oak = id("oak_log");
        var birch = id("birch_log");
        assertEquals(512, site.remaining(HallMaterialBudget.LOGS));
        assertFalse(site.accept(1, Map.of(oak, 320, birch, 193)));
        assertFalse(site.accept(1, id("oak_planks"), 1));
        assertFalse(site.accept(1, id("stripped_oak_log"), 1));
        assertFalse(site.accept(1, id("example:oak_log"), 1));
        assertFalse(site.accept(1, HallMaterialBudget.LOGS, 1));
        assertTrue(site.accept(1, Map.of(oak, 40, birch, 12)));
        assertEquals(32, site.delivered(0, HallMaterialBudget.LOGS));
        assertEquals(20, site.delivered(1, HallMaterialBudget.LOGS));
        assertEquals(460, site.remaining(HallMaterialBudget.LOGS));
        assertTrue(site.accept(1, Map.of(oak, 40, birch, 12)));
        var ledger = new HallProjects();
        ledger.add(site);
        var loaded = HallProjects.read(ledger.write()).project(site.id);
        assertEquals(Map.of(oak, 40, birch, 12), loaded.refundable(0));
        assertEquals(Map.of(oak, 20), loaded.refundable(plan.end(0)));
        assertEquals(460, loaded.remaining(HallMaterialBudget.LOGS));
    }

    @Test void phaseFundingAndPhysicalProgressHaveIndependentUnits() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var site = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(), plan.version(),
                BlockPos.ZERO, Rotation.NONE);
        assertTrue(site.accept(1, Map.of(id("oak_log"), 33, id("andesite"), 32, id("cobblestone"), 272)));
        assertTrue(site.funded(0));
        assertEquals(1, site.delivered(1, HallMaterialBudget.LOGS));
        assertEquals(plan.end(0), site.fundedRun());
        assertEquals(0, site.done);
        assertEquals(Map.of(id("oak_log"), 1), site.refundable(plan.end(0)));
        site.done = plan.end(0);
        assertEquals(1, site.completedPhases());
        assertEquals(0, site.fundedRun());
    }

    @Test void repairEscrowAcceptsRealVariantsOnlyForTheExactOrder() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var site = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(), plan.version(),
                BlockPos.ZERO, Rotation.NONE);
        site.mode = HallProjects.Mode.COMPLETE;
        int index = java.util.stream.IntStream.range(0, plan.work().size())
                .filter(i -> HallMaterialBudget.LOGS.equals(plan.repairMaterial(plan.work().get(i))))
                .findFirst().orElseThrow();
        var birch = id("birch_log");
        assertFalse(site.escrowRepair(1, List.of(index), Map.of(birch, 2)));
        assertFalse(site.escrowRepair(1, List.of(index), Map.of(id("oak_planks"), 1)));
        assertTrue(site.escrowRepair(1, List.of(index), Map.of(birch, 1)));
        assertEquals(Map.of(birch, 1), site.repairPaid);
    }

    @Test void amethystRepairPriceCoversTheMaximumVanillaDrop() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var site = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(), plan.version(),
                BlockPos.ZERO, Rotation.NONE);
        int index = java.util.stream.IntStream.range(0,plan.work().size())
                .filter(i -> id("amethyst_cluster").equals(plan.work().get(i).material()))
                .findFirst().orElseThrow();
        assertEquals(Map.of(id("amethyst_shard"),16),HallRestoration.cost(site,List.of(index)));
    }
}
