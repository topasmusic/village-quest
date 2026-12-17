package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;
import de.quest.data.PlayerQuestData;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.*;

/** NBT fixture and saved data only; no Minecraft world, server or entity tick. */
final class InnDrawingTest {
    @BeforeAll static void registries() { net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap(); }
    @Test void bothObservationsAreReallyPresentInAllFourRotationsOfTheAuthoredAsset() throws Exception {
        try(var input=getClass().getClassLoader().getResourceAsStream("data/village-quest/structure/broken_heartstone_ruin.nbt")) {
            var template=NbtIo.readCompressed(Objects.requireNonNull(input),NbtAccounter.unlimitedHeap());
            var palette=template.getListOrEmpty("palette"); var center=new BlockPos(100,70,200);
            for(int rotation=0;rotation<4;rotation++) {
                var blocks=new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
                for(var raw:template.getListOrEmpty("blocks")) {
                    var row=(CompoundTag)raw; var pos=row.getListOrEmpty("pos");
                    int x=pos.getIntOr(0,0)-3,z=pos.getIntOr(2,0)-3;
                    for(int r=0;r<rotation;r++) { int before=x; x=-z; z=before; }
                    String name=palette.getCompoundOrEmpty(row.getIntOr("state",0)).getStringOr("Name","");
                    var block=BuiltInRegistries.BLOCK.getValue(Identifier.parse(name));
                    blocks.put(center.offset(x,pos.getIntOr(1,0)-1,z),block.defaultBlockState());
                }
                var air=Blocks.AIR.defaultBlockState();
                assertTrue(InnDrawingService.intact(p -> blocks.getOrDefault(p,air),center));
                // Recovering the existing core is not required to preserve a temporary quest prop.
                blocks.put(center,air);
                assertTrue(InnDrawingService.intact(p -> blocks.getOrDefault(p,air),center));
                blocks.put(center.offset(1,-1,0),Blocks.COBBLESTONE.defaultBlockState());
                assertFalse(InnDrawingService.intact(p -> blocks.getOrDefault(p,air),center));
            }
        }
    }
    @Test void enteringTheRadiusOrClickingTheCoreIsNotAnObservation() {
        var center=new BlockPos(10,65,20);
        assertEquals(0,InnDrawingService.observation(center,center));
        assertEquals(0,InnDrawingService.observation(center,center.above()));
        assertEquals(1,InnDrawingService.observation(center,center.offset(2,0,-3)));
        assertEquals(1,InnDrawingService.observation(center,center.offset(-2,0,2)));
        assertEquals(2,InnDrawingService.observation(center,center.offset(1,-1,0)));
        assertEquals(0,InnDrawingService.observation(center,center.offset(0,-1,0)));
        assertEquals(0,InnDrawingService.observation(center,center.offset(2,-1,0)));
    }
    private static InnDrawingMemory.Binding binding(LivingKingdomsState state) {
        var person=state.people().ensure(KingdomMarketPlacesTest.TOWN,KingdomPersonRegistry.Role.INNKEEPER,0).orElseThrow();
        var center=new BlockPos(300,70,400); var source=UUID.randomUUID();
        state.innDrawing().observe(source,center,true);
        return new InnDrawingMemory.Binding(UUID.randomUUID(),person.id(),person.village(),person.name(),new InnDrawingMemory.Site(source,center,true));
    }
    @Test void oneWorldCuratorAndPersonalEvidenceRemainSeparateAcrossRestartsAndSaveSkew() {
        var state=KingdomMarketPlacesTest.state(0); var binding=binding(state);
        assertTrue(state.innDrawing().curate(binding));
        assertFalse(state.innDrawing().curate(new InnDrawingMemory.Binding(UUID.randomUUID(),binding.person(),binding.village(),binding.name(),binding.site())));
        var first=new PlayerQuestData(); var second=new PlayerQuestData();
        InnDrawingProgress.save(first,InnDrawingProgress.begin(binding).observed(1));
        InnDrawingProgress.save(second,InnDrawingProgress.begin(binding));
        var loaded=LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
        var personal=new PlayerQuestData(); personal.setTradeRouteString(InnDrawingProgress.KEY,first.getTradeRouteString(InnDrawingProgress.KEY));
        assertTrue(InnDrawingProgress.read(personal).matches(loaded.innDrawing().binding()));
        assertEquals(1,InnDrawingProgress.read(personal).observations());
        assertEquals(0,InnDrawingProgress.read(second).observations());
        var complete=InnDrawingProgress.read(personal).observed(2).stage(InnDrawingProgress.Stage.COMPLETE);
        InnDrawingProgress.save(personal,complete); loaded.innDrawing().recognize(binding.id());
        assertTrue(LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(loaded)).innDrawing().recognized());
        assertEquals(InnDrawingProgress.Stage.INVESTIGATING,InnDrawingProgress.read(second).stage());
        assertFalse(complete.matches(null));
        assertEquals(binding.site().center(),InnDrawingProgress.read(personal).center());
        assertFalse(InnDrawingService.active(personal));
        assertTrue(InnDrawingService.journal(personal).isEmpty());
        assertEquals(binding.id().toString(),StoryRewardEvidence.drawingProof(personal));
    }
    @Test void futureDataStaysOpaqueAndOldSavesAcquireNoFabricatedSiteOrCompletion() {
        var old=new LivingKingdomsState(); assertTrue(old.innDrawing().sites().isEmpty()); assertNull(old.innDrawing().binding());
        var future=new CompoundTag(); future.putInt("schema",99); future.putString("future","retained");
        var saved=LivingKingdomsState.toNbt(old); saved.put("innDrawing",future);
        var loaded=LivingKingdomsState.fromNbt(saved); loaded.innDrawing().observe(UUID.randomUUID(),new BlockPos(1,65,1),true);
        assertEquals(future,LivingKingdomsState.toNbt(loaded).get("innDrawing"));
        var data=new PlayerQuestData(); data.setTradeRouteString(InnDrawingProgress.KEY,"99/future-record");
        assertNull(InnDrawingProgress.read(data)); assertFalse(InnDrawingProgress.empty(data));
        assertEquals("99/future-record",data.getTradeRouteString(InnDrawingProgress.KEY));
    }
    @Test void aMissingWorldBindingRecoversOnlyTheSamePersonAttemptAndVerifiedSite() {
        var state=KingdomMarketPlacesTest.state(0); var binding=binding(state);
        var entry=InnDrawingProgress.begin(binding).observed(1);
        var person=state.people().person(binding.person()).orElseThrow();
        var recovered=InnDrawingProgress.recoverBinding(entry,person,state.innDrawing().sites());
        assertEquals(binding,recovered);
        assertEquals(1,entry.observations());
        assertNull(InnDrawingProgress.recoverBinding(entry,person,List.of()));
        assertNull(InnDrawingProgress.recoverBinding(entry,person,List.of(new InnDrawingMemory.Site(binding.site().source(),binding.site().center(),false))));
        var different=state.people().ensure(KingdomMarketPlacesTest.TOWN,KingdomPersonRegistry.Role.INNKEEPER,1).orElseThrow();
        assertNull(InnDrawingProgress.recoverBinding(entry,different,state.innDrawing().sites()));
        assertTrue(state.innDrawing().curate(recovered));
        assertFalse(state.innDrawing().curate(new InnDrawingMemory.Binding(UUID.randomUUID(),binding.person(),binding.village(),binding.name(),binding.site())));
    }
}
