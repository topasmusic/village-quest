package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.village.VillageLifeState.VillageKey;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

final class LivingWorldPlacesTest {
    @Test void bothPlacesPersistWithIndependentVersionsAndRecheckAuthority() {
        var state = new LivingKingdomsState();
        var owner = UUID.randomUUID();
        var village = UUID.randomUUID();
        var worker = UUID.randomUUID();
        var anchor = UUID.randomUUID();
        var base = new BlockPos(0, 70, 0);
        var wait = base.offset(1, 0, 0);
        var surface = base.offset(4, 0, 0);
        state.registerCustom(village, owner, VillageKey.overworld(0, 0), base, "Riverbank").orElseThrow();
        var floor = Set.of(wait, wait.north(), surface.north(), surface.north(2), surface.south(), surface.south(2));
        var report = new BuildingScanner.Report(BuildingScanner.Role.STOREHOUSE, BuildingScanner.Status.VALID, Map.of(), Map.of(), floor);
        assertEquals(KingdomAnchorRegistry.Result.APPLIED, state.anchors().bind(owner, village, 0, anchor, -1, base,
                Direction.NORTH, BuildingScanner.Range.BASIC, report, 0, 0));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, state.setDelegate(owner, village, 0, worker, true));
        var places = state.livingWorldPlaces();
        var reception = new LivingWorldPlaces.Binding(anchor, LivingWorldPlaces.Layout.STOREHOUSE_RECEPTION, wait, 0);
        var shop = new LivingWorldPlaces.Binding(anchor, LivingWorldPlaces.Layout.THROUGH, surface, 0);
        assertEquals(LivingWorldPlaces.Result.APPLIED, places.bind(worker, village, 1, 0, reception, 0));
        assertEquals(LivingWorldPlaces.Result.APPLIED, places.bind(owner, village, 1, 0, shop, 0));
        assertEquals(LivingWorldPlaces.Result.STALE, places.bind(owner, village, 1, 0, shop, 0));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, state.setDelegate(owner, village, 1, worker, false));
        assertEquals(LivingWorldPlaces.Result.DENIED, places.bind(worker, village, 1, 1, reception, 0));
        var reloaded = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
        var restored = reloaded.livingWorldPlaces();
        assertEquals(1, restored.binding(village, LivingWorldPlaces.Kind.RECEPTION).orElseThrow().revision());
        assertEquals(1, restored.binding(village, LivingWorldPlaces.Kind.WORKPLACE).orElseThrow().revision());
        assertTrue(restored.active(village, LivingWorldPlaces.Kind.WORKPLACE, 0).isEmpty());
        reloaded.anchors().observe(anchor, 0, report, 0);
        assertTrue(restored.active(village, LivingWorldPlaces.Kind.RECEPTION, 0).isPresent());
        assertTrue(restored.active(village, LivingWorldPlaces.Kind.WORKPLACE, 0).isPresent());
    }

    @Test void theSingleWorkBayAndThroughWorkplaceRequireDifferentClearPaths() {
        var surface = new BlockPos(0, 70, 0);
        var floor = Set.of(surface.north(), surface.north(2), surface.south(), surface.north(2).east(), surface.north(3));
        var bay = LivingWorldPlaces.geometry(LivingWorldPlaces.Layout.SIDE_BAY, surface, Direction.NORTH, floor).orElseThrow();
        assertEquals(surface.north(2), bay.approach());
        assertNull(bay.assist());
        assertEquals(surface.north(2).east(), bay.waiting());
        assertEquals(surface.north(3), bay.exit());
        assertTrue(LivingWorldPlaces.geometry(LivingWorldPlaces.Layout.THROUGH, surface, Direction.NORTH, floor).isEmpty());
    }

    @Test void feedbackIdentifiesTheMissingWorkingPositionWithoutAcceptingAnObstructionAsAWaitingBay() {
        var table = new BlockPos(0, 70, 0);
        var work = table.north();
        var door = work.north();
        assertEquals(LivingWorldPlaces.Problem.WORK_SIDE, LivingWorldPlaces.inspect(
                LivingWorldPlaces.Layout.SIDE_BAY, table, Direction.NORTH, Set.of(door)).problem());
        assertEquals(LivingWorldPlaces.Problem.APPROACH, LivingWorldPlaces.inspect(
                LivingWorldPlaces.Layout.SIDE_BAY, table, Direction.NORTH, Set.of(work)).problem());
        assertEquals(LivingWorldPlaces.Problem.WAITING, LivingWorldPlaces.inspect(
                LivingWorldPlaces.Layout.SIDE_BAY, table, Direction.NORTH, Set.of(work, door)).problem());
        assertEquals(LivingWorldPlaces.Problem.SECOND_EXIT, LivingWorldPlaces.inspect(
                LivingWorldPlaces.Layout.THROUGH, table, Direction.NORTH, Set.of(work, door, table.south())).problem());
    }
}
