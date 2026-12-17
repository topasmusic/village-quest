package de.quest.hall;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HallBuildRecoveryTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void finalRelicsAuditCanResumeFromAnEmptyCellWithoutOverwritingOtherBlocks() {
        var expected = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        assertEquals(HallConstruction.CellAction.PLACE, HallConstruction.cellAction(expected,
                Blocks.AIR.defaultBlockState(), true, true, true, true));
        assertEquals(HallConstruction.CellAction.ACCEPT, HallConstruction.cellAction(expected,
                expected, false, false, false, true));
        assertEquals(HallConstruction.CellAction.BLOCKED, HallConstruction.cellAction(expected,
                Blocks.CHEST.defaultBlockState(), false, true, true, true));
        assertEquals(HallConstruction.CellAction.BLOCKED, HallConstruction.cellAction(expected,
                Blocks.AIR.defaultBlockState(), true, true, false, true));
        assertEquals(HallConstruction.CellAction.BLOCKED, HallConstruction.cellAction(expected,
                expected, false, true, true, false));
    }

    @Test void rotatedRelicsMasonryReplaysUnrecordedWorkWithoutReplacingForeignOrCreditingTwice() {
        var plan=HallPlan.get(HallPlan.Kind.RELICS);
        var project=new HallProjects.Project(UUID.randomUUID(),UUID.randomUUID(),plan.kind(),plan.version(),
                new BlockPos(-29,66,-68),Rotation.CLOCKWISE_90);
        int index=java.util.stream.IntStream.range(0,plan.work().size())
                .filter(i -> {
                    var work=plan.work().get(i);
                    return work.phase()==1 && work.pos().getY()<=3
                            && work.block().equals(Identifier.withDefaultNamespace("deepslate_bricks"));
                }).findFirst().orElseThrow();
        var step=plan.work().get(index);
        var pos=project.at(step.pos());
        assertNotEquals(step.pos(),pos);
        var materials=new java.util.TreeMap<Identifier,Integer>();
        for (int phase=0;phase<=step.phase();phase++)
            plan.cost(phase).forEach((item,amount)->materials.merge(HallMaterialBudget.example(item),amount,Integer::sum));
        assertTrue(project.accept(1,materials));
        assertTrue(project.funded(step.phase()));

        var world=mock(ServerLevel.class);
        var player=mock(ServerPlayer.class);
        var border=mock(WorldBorder.class);
        var cache=mock(ServerChunkCache.class);
        var host=mock(LevelChunk.class,withSettings().extraInterfaces(AttachmentTarget.class));
        var chunk=(AttachmentTarget)host;
        var receipt=new AtomicReference<CompoundTag>();
        var state=new AtomicReference<BlockState>(Blocks.STONE.defaultBlockState());
        var writes=new ArrayList<BlockState>();
        when(world.getChunkSource()).thenReturn(cache);
        when(cache.getChunkNow(pos.getX()>>4,pos.getZ()>>4)).thenReturn(host);
        when(chunk.getAttached(org.mockito.ArgumentMatchers.<AttachmentType<CompoundTag>>any())).thenAnswer(call->receipt.get());
        when(chunk.setAttached(org.mockito.ArgumentMatchers.<AttachmentType<CompoundTag>>any(),any(CompoundTag.class)))
                .thenAnswer(call->receipt.getAndSet(call.getArgument(1)));
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isWithinBounds(pos)).thenReturn(true);
        when(world.mayInteract(player,pos)).thenReturn(true);
        when(world.getBlockState(any(BlockPos.class))).thenAnswer(call->pos.equals(call.getArgument(0))?state.get():Blocks.AIR.defaultBlockState());
        when(world.getEntities(isNull(net.minecraft.world.entity.Entity.class),any(net.minecraft.world.phys.AABB.class),any())).thenReturn(List.of());
        when(world.setBlock(eq(pos),any(BlockState.class),anyInt())).thenAnswer(call-> {
            BlockState replacement=call.getArgument(1);
            writes.add(replacement);
            state.set(replacement);
            return true;
        });

        assertFalse(HallConstruction.reconcileCell(world,player,project,step,index,pos));
        assertTrue(writes.isEmpty());
        state.set(Blocks.AIR.defaultBlockState());
        assertTrue(HallConstruction.reconcileCell(world,player,project,step,index,pos));
        assertTrue(HallConstruction.recorded(world,project,index,pos));
        assertEquals(List.of(step.state(project.rotation)),writes);
        state.set(Blocks.AIR.defaultBlockState());
        assertFalse(HallConstruction.reconcileCell(world,player,project,step,index,pos));
        state.set(step.state(project.rotation));
        assertTrue(HallConstruction.reconcileCell(world,player,project,step,index,pos));
        assertEquals(1,writes.size());
    }

    @Test void bulkRestorationRejectsStalePositionsAndCountsMoreThanTheOldSixtyFourRowLimit() {
        var plan=HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var project=new HallProjects.Project(UUID.randomUUID(),UUID.randomUUID(),plan.kind(),plan.version(),
                new BlockPos(-29,66,-68),Rotation.CLOCKWISE_90);
        var byMaterial=new java.util.LinkedHashMap<Identifier,List<Integer>>();
        for (int i=0;i<plan.work().size();i++) {
            var material=plan.repairMaterial(plan.work().get(i));
            if (material!=null && plan.repairAmount(plan.work().get(i))>0)
                byMaterial.computeIfAbsent(material,key -> new ArrayList<>()).add(i);
        }
        var group=byMaterial.entrySet().stream().filter(entry -> entry.getValue().size()>64).findFirst().orElseThrow();
        var all=List.copyOf(group.getValue());
        var allowable=java.util.Set.copyOf(all);
        assertTrue(HallRestoration.selectionMatches(all,allowable,true));
        assertFalse(HallRestoration.selectionMatches(all.subList(0,64),allowable,true));
        assertTrue(HallRestoration.selectionMatches(all.subList(0,64),allowable,false));
        assertFalse(HallRestoration.selectionMatches(List.of(-1),allowable,false));
        assertEquals(all.stream().mapToInt(i -> plan.repairAmount(plan.work().get(i))).sum(),
                HallRestoration.cost(project,all).get(group.getKey()));
    }

    @Test void existingReceiptsDoNotPayForAPotentiallyHarvestedBlockAgain() {
        assertTrue(HallConstruction.canRecreate(false,true));
        assertTrue(HallConstruction.canRecreate(true,false));
        assertFalse(HallConstruction.canRecreate(true,true));
    }

    @Test void finalVerificationAndPhysicalBlockProgressHaveDistinctCompletionStates() {
        assertEquals(99, HallConstruction.progressPercent(943, 943, false));
        assertEquals(100, HallConstruction.progressPercent(943, 943, true));
        assertEquals(0, HallConstruction.progressPercent(0, 943, false));
    }
}
