package de.quest.caravan;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

final class TradeRouteSurfaceResolverTest {
    @Test
    void yAwareSearchNeverEscapesItsRecordedElevationBand() {
        assertEquals(List.of(35, 36, 34, 37, 33, 38, 32),
                TradeRouteSurfaceResolver.verticalCandidates(35, 3));
    }

    @Test
    void zeroToleranceChecksOnlyTheRecordedTunnelOrBridgeLevel() {
        assertEquals(List.of(-22), TradeRouteSurfaceResolver.verticalCandidates(-22, 0));
    }

    @Test
    void slabAndStairHeightSupportCaravanFootingButFenceDoesNot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        assertEquals(true, TradeRouteSurfaceResolver.supportsFooting(
                Shapes.box(0, 0, 0, 1, 0.5, 1)));
        assertEquals(true, TradeRouteSurfaceResolver.supportsFooting(
                Shapes.box(0, 0, 0, 1, 1, 1)));
        assertEquals(false, TradeRouteSurfaceResolver.supportsFooting(
                Shapes.box(0.4, 0, 0.4, 0.6, 1.5, 0.6)));
        assertEquals(false, TradeRouteSurfaceResolver.supportsFooting(Shapes.empty()));
        assertEquals(true, TradeRouteSurfaceResolver.supportsFooting(
                Blocks.STONE_STAIRS.defaultBlockState().getCollisionShape(
                        EmptyBlockGetter.INSTANCE, BlockPos.ZERO)));
        assertEquals(true, TradeRouteSurfaceResolver.supportsFooting(
                Blocks.STONE_SLAB.defaultBlockState().getCollisionShape(
                        EmptyBlockGetter.INSTANCE, BlockPos.ZERO)));
        assertEquals(false, TradeRouteSurfaceResolver.supportsFooting(
                Blocks.OAK_FENCE.defaultBlockState().getCollisionShape(
                        EmptyBlockGetter.INSTANCE, BlockPos.ZERO)));
        assertEquals(false, TradeRouteSurfaceResolver.supportsFooting(
                Blocks.END_ROD.defaultBlockState().getCollisionShape(
                        EmptyBlockGetter.INSTANCE, BlockPos.ZERO)));
    }

    @Test
    void surveysNativeStairsAndSlabsAndFindsAnObstructionInATwoBlockTunnel() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var blocks = new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        var world=org.mockito.Mockito.mock(net.minecraft.world.level.BlockGetter.class);
        org.mockito.Mockito.when(world.getBlockState(org.mockito.ArgumentMatchers.any(BlockPos.class))).thenAnswer(
                call->blocks.getOrDefault(call.getArgument(0),Blocks.AIR.defaultBlockState()));
        for(int x=0;x<=19;x++) {
            int y=64+x/5;
            var state=x%5==0?Blocks.STONE_STAIRS:x%5==4?Blocks.STONE_SLAB:Blocks.STONE;
            blocks.put(new BlockPos(x,y-1,0),state.defaultBlockState());
            blocks.put(new BlockPos(x,y+2,0),Blocks.STONE.defaultBlockState());
        }
        var home=new TradeRouteGeometry.RoutePoint(0,64,0);
        var village=new TradeRouteGeometry.RoutePoint(19,67,0);
        TradeRouteSurveyPathPolicy.SafeFooting support=(x,y,z)->TradeRouteSurfaceResolver.footingProblem(world,new BlockPos(x,y,z))==null;
        assertEquals(true, TradeRouteSurveyPathPolicy.hasSafeLandSegment(home,village,support));
        var obstruction=new BlockPos(9,66,0);
        blocks.put(obstruction,Blocks.STONE.defaultBlockState());
        assertEquals(TradeRouteSurfaceResolver.FootingProblem.HEADROOM,
                TradeRouteSurfaceResolver.footingProblem(world,obstruction.below()));
        assertEquals(false,TradeRouteSurveyPathPolicy.hasSafeLandSegment(home,village,support));
        blocks.remove(obstruction);
        blocks.put(new BlockPos(9,64,0),Blocks.WATER.defaultBlockState());
        assertEquals(TradeRouteSurfaceResolver.FootingProblem.WATER,
                TradeRouteSurfaceResolver.footingProblem(world,new BlockPos(9,65,0)));
        assertEquals(false,TradeRouteSurveyPathPolicy.hasSafeLandSegment(home,village,support));
    }

    @Test
    void openWoodenDoorLeavesRoomForAMerchantButClosedDoorBlocksIt() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var feet = new BlockPos(-302, 67, -480);
        var blocks = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        var world = org.mockito.Mockito.mock(net.minecraft.world.level.BlockGetter.class);
        org.mockito.Mockito.when(world.getBlockState(org.mockito.ArgumentMatchers.any(BlockPos.class))).thenAnswer(
                call -> blocks.getOrDefault(call.getArgument(0), Blocks.AIR.defaultBlockState()));
        blocks.put(feet.below(), Blocks.STONE.defaultBlockState());
        var door = Blocks.OAK_DOOR.defaultBlockState();
        var open = net.minecraft.world.level.block.DoorBlock.OPEN;
        var half = net.minecraft.world.level.block.DoorBlock.HALF;
        var upper = net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;
        blocks.put(feet, door);
        blocks.put(feet.above(), door.setValue(half, upper));
        assertEquals(TradeRouteSurfaceResolver.FootingProblem.HEADROOM,
                TradeRouteSurfaceResolver.footingProblem(world, feet));
        blocks.put(feet, door.setValue(open, true));
        blocks.put(feet.above(), door.setValue(half, upper).setValue(open, true));
        org.junit.jupiter.api.Assertions.assertNull(TradeRouteSurfaceResolver.footingProblem(world, feet));
        blocks.put(feet.above(), Blocks.STONE.defaultBlockState());
        assertEquals(TradeRouteSurfaceResolver.FootingProblem.HEADROOM,
                TradeRouteSurfaceResolver.footingProblem(world, feet));
    }
}
