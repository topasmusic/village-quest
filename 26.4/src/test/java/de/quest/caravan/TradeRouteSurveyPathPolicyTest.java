package de.quest.caravan;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.quest.caravan.TradeRouteGeometry.RoutePoint;
import org.junit.jupiter.api.Test;

final class TradeRouteSurveyPathPolicyTest {
    @Test void connectsTheActualCouncilArrivalAroundTheDoorwayInSmallBatches() {
        var council = new RoutePoint(-302, 67, -480);
        var road = new RoutePoint(-311, 66, -480);
        TradeRouteSurveyPathPolicy.SafeFooting path = (x, y, z) ->
                (x == -302 && y == 67 && z >= -480 && z <= -475)
                || (z == -475 && y == 66 && x >= -311 && x <= -303)
                || (x == -311 && y == 66 && z >= -480 && z <= -475);
        var search = new TradeRouteSurveyPathPolicy.Search(council, road, path,
                (x, y, z) -> true, null, false, true, true);
        TradeRouteSurveyPathPolicy.Inspection result;
        int batches = 0;
        do {
            result = search.advance(2);
            batches++;
        } while (result == null);
        assertTrue(batches > 1);
        assertTrue(result.walkable());
        assertFalse(new TradeRouteSurveyPathPolicy.Search(council, road,
                (x, y, z) -> x != -302 && path.exists(x, y, z), (x, y, z) -> true,
                null, false, true, true).advance(500).walkable());
    }

    @Test void rejectsCardinalAscentWithBlockedSweptHeadroom() {
        var start = new RoutePoint(0, 64, 0);
        var end = new RoutePoint(1, 65, 0);
        TradeRouteSurveyPathPolicy.SafeFooting path = (x, y, z) ->
                z == 0 && (x == 0 && y == 64 || x == 1 && y == 65);
        assertTrue(new TradeRouteSurveyPathPolicy.Search(start, end, path,
                (x,y,z) -> true, null, false, true, true).advance(50).walkable());
        assertFalse(new TradeRouteSurveyPathPolicy.Search(start, end, path,
                (x,y,z) -> x != 0 || y != 65, null, false, true, true).advance(50).walkable());
    }

    @Test void reportedEndpointCoordinatesAcceptAGentleGradeAndLocateAGap() {
        var home = new RoutePoint(-776, 64, 838);
        var village = new RoutePoint(-827, 67, 641);
        TradeRouteSurveyPathPolicy.SafeFooting gentleGrade = (x, y, z) ->
                x == Math.round(-776 + (838-z)*(-51/197.0)) && y == 64 + Math.round((838-z)*3/197.0);

        assertTrue(TradeRouteSurveyPathPolicy.inspect(home, village, gentleGrade).walkable());
        var broken = TradeRouteSurveyPathPolicy.inspect(home, village, (x, y, z) ->
                (z >= 741 || z < 737) && gentleGrade.exists(x, y, z));
        assertFalse(broken.walkable());
        assertEquals(741, broken.lastFooting().z());
    }
    @Test
    void acceptsSafeTunnelStairsOffsetFromTheStraightSurveyLine() {
        assertTrue(TradeRouteSurveyPathPolicy.hasSafeLandSegment(
                new RoutePoint(0, 30, 0), new RoutePoint(24, 36, 0),
                (x, y, z) -> z == Math.min(3, Math.min(x, 24 - x))
                        && y == 30 + x / 4));
    }

    @Test
    void rejectsARealGapAndDoesNotEscapeToMountainSurface() {
        assertFalse(TradeRouteSurveyPathPolicy.hasSafeLandSegment(
                new RoutePoint(0, 30, 0), new RoutePoint(24, 36, 0),
                (x, y, z) -> x < 10 || x > 15));
        assertFalse(TradeRouteSurveyPathPolicy.hasSafeLandSegment(
                new RoutePoint(0, 30, 0), new RoutePoint(24, 36, 0),
                (x, y, z) -> y >= 80));
    }

    @Test
    void nearbyParallelRoadCannotSubstituteForAnUnsafeRecordedEndpoint() {
        assertFalse(TradeRouteSurveyPathPolicy.hasSafeLandSegment(
                new RoutePoint(0, 30, 0), new RoutePoint(24, 30, 0),
                (x, y, z) -> z == 3 && y == 30));
    }

    @Test void waypointRequiresTheSameReachableLandingForBothSegments() {
        var home = new RoutePoint(0, 64, -1);
        var waypoint = new RoutePoint(10, 64, 0);
        var village = new RoutePoint(20, 64, 1);
        TradeRouteSurveyPathPolicy.SafeFooting floor=(x,y,z)->
                y==64 && (z == -1 && x>=0 && x<=11 || z == 1 && x>=9 && x<=20);
        var left=TradeRouteSurveyPathPolicy.inspect(home,waypoint,floor,(x,y,z)->true,null,true);
        assertTrue(left.walkable());
        assertTrue(TradeRouteSurveyPathPolicy.inspect(waypoint,village,floor).walkable());
        assertFalse(TradeRouteSurveyPathPolicy.inspect(waypoint,village,floor,(x,y,z)->true,left.arrivals(),false).walkable());
        TradeRouteSurveyPathPolicy.SafeFooting connected=(x,y,z)->floor.exists(x,y,z) || x==10 && y==64 && z==0;
        var joined=TradeRouteSurveyPathPolicy.inspect(home,waypoint,connected,(x,y,z)->true,null,true);
        assertTrue(TradeRouteSurveyPathPolicy.inspect(waypoint,village,connected,(x,y,z)->true,joined.arrivals(),false).walkable());
    }
}
