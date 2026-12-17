package de.quest.caravan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import de.quest.caravan.TradeRouteGeometry.RoutePoint;
import de.quest.caravan.TradeRouteGeometry.RouteSurveyPoint;
import de.quest.caravan.TradeRouteSurveyValidation.Outcome;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class TradeRouteSurveyValidationTest {
    @Test void certifiesALongUnmarkedLegAcrossObservedUnloadedChunks() {
        class Window implements TradeRouteSurveyTerrain.LoadedTerrain {
            int center;
            int blocked = Integer.MIN_VALUE;

            @Override public boolean accessible(int x, int z) {
                return Math.abs(x - center) <= 32;
            }

            @Override public byte measureCell(BlockPos feet) {
                if (!accessible(feet.getX(), feet.getZ())) throw new AssertionError("Unloaded terrain read");
                return feet.getY() == 64 && feet.getZ() == 0 && feet.getX() != blocked
                        ? TradeRouteSurveyTerrain.SAFE | TradeRouteSurveyTerrain.CLEAR : TradeRouteSurveyTerrain.CLEAR;
            }

            @Override public int measureSurface(int x, int z) {
                if (!accessible(x, z)) throw new AssertionError("Unloaded terrain read");
                return 64 << 2;
            }
        }
        var world = new Window();
        var terrain = new TradeRouteSurveyTerrain(world);
        for (int x = 0; x <= 360; x++) {
            world.center = x;
            terrain.observeAround(new BlockPos(x, 64, 0), 28);
        }
        assertEquals(Outcome.OK, complete(validation(terrain, land(0, 0), land(360, 0))).outcome());
        terrain.invalidate(new BlockPos(145, 63, 0));
        assertEquals(Outcome.NEEDS_OBSERVATION, complete(validation(terrain, land(0, 0), land(360, 0))).outcome());
        world.center = 145;
        world.blocked = 145;
        assertEquals(TradeRouteSurveyTerrain.CLEAR, terrain.cell(145, 64, 0));
        assertNotEquals(Outcome.OK, complete(validation(terrain, land(0, 0), land(360, 0))).outcome());
    }

    @Test void connectsAnOrderedBendWhenTheMiddleSegmentHadAlreadyUnloaded() {
        var marks = List.of(land(0, 0), land(320, 0), land(320, 120), land(0, 120));
        var terrain = new Ground(x -> true, x -> false) {
            @Override boolean road(int x, int z) {
                return z == 0 && x >= 0 && x <= 320 || x == 320 && z >= 0 && z <= 120
                        || z == 120 && x >= 0 && x <= 320;
            }
        };
        assertEquals(Outcome.OK, complete(validation(terrain, marks.toArray(RouteSurveyPoint[]::new))).outcome());
    }

    @Test void distinguishesUnloadedShoulderFromARequiredUnobservedCorridor() {
        var shoulderMissing = new Ground(x -> true, x -> false) {
            @Override boolean available(int x, int z) { return z == 0; }
        };
        assertEquals(Outcome.OK, complete(validation(shoulderMissing, land(0, 0), land(90, 0))).outcome());

        var noCoverage = new Ground(x -> x != 44, x -> false);
        var incomplete = complete(validation(noCoverage, land(0, 0), land(90, 0)));
        assertEquals(Outcome.NEEDS_OBSERVATION, incomplete.outcome());
        assertEquals(44, incomplete.position().x());
        assertEquals(Outcome.OK, complete(validation(new Ground(x -> true, x -> false), land(0, 0), land(90, 0))).outcome());
    }

    @Test void aHoleOrAnEditedCheckedColumnCannotAuthorizeAnInstall() {
        var validation = validation(new Ground(x -> true, x -> false), land(0, 0), land(100, 0));
        for (int i = 0; i < 10; i++) assertNull(validation.advance(4));
        validation.terrainChanged(new BlockPos(0, 63, 0));
        var changed = validation.advance(4);
        assertEquals(Outcome.CHANGED, changed.outcome());
        assertEquals(new RoutePoint(0, 63, 0), changed.position());

        var hole = complete(validation(new Ground(x -> true, x -> x == 44), land(0, 0), land(90, 0)));
        assertEquals(Outcome.UNSAFE, hole.outcome());
        assertEquals(43, hole.position().x());
    }

    @Test void unknownShoulderOfVerifiedLegDoesNotHideACompletelyObservedLaterGap() {
        var terrain = new Ground(x -> true, x -> x == 70) {
            @Override boolean available(int x, int z) { return x >= 30 || z == 0; }
            @Override boolean road(int x, int z) { return z == 0 && super.road(x, z); }
        };
        var result = complete(validation(terrain, land(0, 0), land(45, 0), land(90, 0)));
        assertEquals(Outcome.UNSAFE, result.outcome());
        assertEquals(2, result.segment());
        assertEquals(69, result.position().x());
    }

    @Test void anUnobservedLandingMayConnectAnOtherwiseObservedNextLeg() {
        var terrain = new Ground(x -> true, x -> false) {
            @Override boolean available(int x, int z) { return z != 1 || x < 36 || x > 45; }
            @Override boolean road(int x, int z) {
                return z == 0 && (x <= 45 || x >= 90) || z == 1 && x >= 33 && x <= 91;
            }
        };
        var result = complete(validation(terrain, land(0, 0), land(45, 0), land(90, 0)));
        assertEquals(Outcome.NEEDS_OBSERVATION, result.outcome());
        assertEquals(1, result.segment());
        assertEquals(36, result.position().x());
    }

    @Test void requiresOceanCoverageAndADryDockButAcceptsLandAboveWater() {
        var ground = new Ground(x -> true, x -> false) {
            @Override public byte water(int x, int z) {
                return x < 10 || x > 90 ? TradeRouteSurveyTerrain.LAND : TradeRouteSurveyTerrain.OCEAN;
            }
            @Override boolean road(int x, int z) { return x < 10 || x > 90; }
        };
        var ferry = new RouteSurveyPoint(new RoutePoint(50, 64, 0), true);
        assertEquals(Outcome.OK, complete(validation(ground, land(0, 0), ferry, land(100, 0))).outcome());
        var river = new Ground(x -> true, x -> false) {
            @Override public byte water(int x, int z) {
                return x < 10 || x > 90 ? TradeRouteSurveyTerrain.LAND : TradeRouteSurveyTerrain.INLAND;
            }
            @Override boolean road(int x, int z) { return x < 10 || x > 90; }
        };
        assertEquals(Outcome.INLAND_WATER, complete(validation(river, land(0, 0), ferry, land(100, 0))).outcome());
        var bridge = new Ground(x -> true, x -> false) {
            @Override public byte water(int x, int z) { return TradeRouteSurveyTerrain.INLAND; }
        };
        assertEquals(Outcome.OK, complete(validation(bridge, land(0, 0), land(100, 0))).outcome());
    }

    @Test void keepsFortyEightMarksAndARealTurnCloseToTheImplicitArrival() {
        var home = land(0, 0);
        var destination = land(200, 0);
        List<RouteSurveyPoint> marks = new ArrayList<>();
        for (int x = 10; x < 198; x += 4) marks.add(land(x, 2));
        marks.add(land(200, 2));
        assertEquals(48, marks.size());
        assertEquals(marks, TradeRouteSurveyData.normalizedSurveyPoints(marks, home.point(), destination.point()));
        marks.add(destination);
        assertEquals(48, TradeRouteSurveyData.normalizedSurveyPoints(marks, home.point(), destination.point()).size());
    }

    private static TradeRouteSurveyValidation validation(TradeRouteSurveyValidation.Terrain terrain, RouteSurveyPoint... path) {
        return new TradeRouteSurveyValidation(List.of(path), true, true, terrain);
    }

    private static RouteSurveyPoint land(int x, int z) {
        return new RouteSurveyPoint(new RoutePoint(x, 64, z), false);
    }

    private static TradeRouteSurveyValidation.Result complete(TradeRouteSurveyValidation validation) {
        TradeRouteSurveyValidation.Result result = null;
        for (int i = 0; result == null && i < 2_000; i++) result = validation.advance(16);
        assertNotNull(result);
        return result;
    }

    private static class Ground implements TradeRouteSurveyValidation.Terrain {
        private final IntPredicate observed;
        private final IntPredicate hole;

        Ground(IntPredicate observed, IntPredicate hole) {
            this.observed = observed;
            this.hole = hole;
        }

        boolean available(int x, int z) { return observed.test(x); }

        boolean road(int x, int z) { return !hole.test(x); }

        @Override public byte cell(int x, int y, int z) {
            if (!available(x, z)) return TradeRouteSurveyTerrain.UNKNOWN;
            if (y == 64 && road(x, z)) return TradeRouteSurveyTerrain.SAFE | TradeRouteSurveyTerrain.CLEAR;
            return y >= 64 ? TradeRouteSurveyTerrain.CLEAR : 0;
        }

        @Override public byte water(int x, int z) { return TradeRouteSurveyTerrain.LAND; }
    }
}
