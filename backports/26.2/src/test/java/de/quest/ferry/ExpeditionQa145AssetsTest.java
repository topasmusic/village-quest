package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class ExpeditionQa145AssetsTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void compactForgePreservesEachQuestStationAndItsAccessibleFaceInEveryRotation() throws Exception {
        var old=read("forgotten_kingdom/royal_forge");
        var fresh=read("forgotten_kingdom/royal_forge_compact");
        double proportion=(double)area(fresh)/area(old);
        assertTrue(proportion>.48 && proportion<.55);
        var stop=FerryExpeditions.Stop.FORGE;
        var oldPuzzle=PhaseBAdventureDesign.puzzle(stop);
        for (var turn:Rotation.values()) {
            var origin=new BlockPos(-61,70,441);
            var layout=new FerryExpeditions.Layout(origin,origin,turn,0,0,FerryExpeditions.Layout.COMPACT_FORGE_REVISION);
            var restored=FerryExpeditions.Layout.read(layout.write());
            var puzzle=PhaseBAdventureDesign.puzzle(stop,restored);
            assertEquals(oldPuzzle.solution(),puzzle.solution());
            assertEquals(oldPuzzle.pieces(),puzzle.pieces());
            assertEquals("forgotten_kingdom/royal_forge_compact",FerryPlacement.authoredTemplate(stop,restored));
            var map=states(fresh,origin,turn);
            for (var anchor:puzzle.anchors()) {
                var point=origin.offset(anchor.position().rotate(turn));
                assertTrue(map.get(point).is(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(anchor.block()))));
                var facing=point.relative(turn.rotate(anchor.face()));
                assertTrue(map.get(facing).isAir(),facing.toString());
                assertTrue(map.get(facing.above()).isAir(),facing.toString());
            }
            var template=new StructureTemplate();
            template.load(BuiltInRegistries.BLOCK,fresh);
            var bounds=template.getBoundingBox(new StructurePlaceSettings().setRotation(turn),origin);
            assertTrue(bounds.isInside(origin.offset(puzzle.entry().rotate(turn))));
        }
    }

    @Test void vaultStairAirMissionMaskRotatesWithoutChangingOriginalStairs() throws Exception {
        var old=states(read("ferry_road/v3/approach"),BlockPos.ZERO,Rotation.NONE);
        var fresh=read("ferry_road/v4/approach");
        for (var turn:Rotation.values()) {
            var blocks=states(fresh,BlockPos.ZERO,turn);
            for (var entry:old.entrySet()) {
                assertSame(entry.getValue().rotate(turn),blocks.get(entry.getKey().rotate(turn)),entry.getKey().toString());
            }
            for (int along=0;along<25;along++) for (int x=16;x<=22;x++) {
                for (int y=25;y<=36;y++) assertTrue(blocks.get(new BlockPos(x,y,along).rotate(turn)).isAir());
            }
            assertNull(blocks.get(new BlockPos(38,36,36).rotate(turn)));
        }
    }

    @Test void cedricBookAndLootExistExactlyOnceAndReplacementIsEmpty() throws Exception {
        var vault=read("ferry_road/v4/vault");
        var replacement=read("ferry_road/v4/vault_without_stash");
        var position=new BlockPos(2,1,41);
        assertTrue(block(vault,position).getCompoundOrEmpty("nbt").getString("LootTable").isEmpty());
        var loot=block(vault,position).getCompoundOrEmpty("nbt").getListOrEmpty("Items");
        var counts=new HashMap<String,Integer>();
        CompoundTag contents=null;
        for (var raw:loot) {
            var stack=(CompoundTag)raw;
            counts.merge(stack.getStringOr("id",""),stack.getIntOr("count",0),Integer::sum);
            if (stack.getStringOr("id","").equals("minecraft:written_book"))
                contents=stack.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:written_book_content");
        }
        assertEquals(Map.of("minecraft:diamond",16,"minecraft:gold_ingot",12,"minecraft:emerald",8,
                "minecraft:golden_apple",1,"minecraft:written_book",1),counts);
        var book=WrittenBookContent.CODEC.parse(NbtOps.INSTANCE,Objects.requireNonNull(contents)).getOrThrow();
        assertEquals("Cedric",book.author());
        assertEquals("The Smuggler's Last Note",book.title().raw());
        assertEquals(5,book.pages().size());
        for (int i=0;i<5;i++) {
            var page=assertInstanceOf(net.minecraft.network.chat.contents.TranslatableContents.class,book.pages().get(i).raw().getContents());
            assertEquals("quest.village-quest.ferry.cedric.page."+(i+1),page.getKey());
        }
        assertTrue(block(replacement,position).getCompoundOrEmpty("nbt").getListOrEmpty("Items").isEmpty());
        var blocks=states(vault,BlockPos.ZERO,Rotation.NONE);
        assertTrue(blocks.get(new BlockPos(4,1,43)).isAir());
        assertTrue(blocks.get(new BlockPos(4,2,43)).isAir());
        for(int y=6;y<=9;y++) assertTrue(blocks.get(new BlockPos(10,y,44)).is(Blocks.IRON_CHAIN));
        assertTrue(blocks.get(new BlockPos(10,10,44)).is(Blocks.TUFF_BRICKS));
    }

    @Test void allNewLootContainersReferToThematicNativeTables() throws Exception {
        var paths=List.of("ferry_road/v4/inn","ferry_road/v4/ruin","ferry_road/v4/vault",
                "forgotten_kingdom/royal_forge_compact","forgotten_kingdom/royal_castle_terraced",
                "forgotten_kingdom/royal_crypt_supply","forgotten_kingdom/last_watch_supply",
                "forgotten_kingdom/lost_cargo_supply","forgotten_kingdom/old_workshop_supply");
        for (var path:paths) {
            var nbt=read(path);
            int tables=0;
            for (var raw:nbt.getListOrEmpty("blocks")) {
                var entry=(CompoundTag)raw;
                var entity=entry.getCompoundOrEmpty("nbt");
                var resource=entity.getStringOr("LootTable","");
                if (!resource.startsWith("village-quest:expedition/")) continue;
                tables++;
                assertTrue(entity.getListOrEmpty("Items").isEmpty(),path);
                String file="/data/village-quest/loot_table/"+resource.substring(resource.indexOf(':')+1)+".json";
                try (var reader=new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream(file)),StandardCharsets.UTF_8)) {
                    var table=JsonParser.parseReader(reader).getAsJsonObject();
                    assertEquals("minecraft:chest",table.get("type").getAsString());
                    for (var pool:table.getAsJsonArray("pools")) for (var row:pool.getAsJsonObject().getAsJsonArray("entries")) {
                        if (row.getAsJsonObject().has("name")) assertTrue(BuiltInRegistries.ITEM.containsKey(
                                Identifier.parse(row.getAsJsonObject().get("name").getAsString())),file);
                    }
                }
            }
            assertTrue(tables>0,path);
        }
    }

    private CompoundTag read(String path) throws Exception {
        String resource="/data/village-quest/structure/"+path+".nbt";
        try (var input=Objects.requireNonNull(getClass().getResourceAsStream(resource),resource)) {
            return NbtIo.readCompressed(input,NbtAccounter.unlimitedHeap());
        }
    }

    private static int area(CompoundTag template) {
        var size=template.getListOrEmpty("size");
        return size.getIntOr(0,0)*size.getIntOr(2,0);
    }

    private static CompoundTag block(CompoundTag template,BlockPos pos) {
        return template.getListOrEmpty("blocks").stream().map(CompoundTag.class::cast)
                .filter(row -> local(row).equals(pos)).findFirst().orElseThrow();
    }

    private static BlockPos local(CompoundTag row) {
        var list=row.getListOrEmpty("pos");
        return new BlockPos(list.getIntOr(0,-1),list.getIntOr(1,-1),list.getIntOr(2,-1));
    }

    private static Map<BlockPos,BlockState> states(CompoundTag template,BlockPos origin,Rotation turn) {
        var palette=template.getListOrEmpty("palette");
        var blocks=new HashMap<BlockPos,BlockState>();
        for (var raw:template.getListOrEmpty("blocks")) {
            var row=(CompoundTag)raw;
            var rawState=(CompoundTag)palette.get(row.getIntOr("state",-1));
            var id=Identifier.parse(rawState.getStringOr("Name",""));
            assertTrue(BuiltInRegistries.BLOCK.containsKey(id),id.toString());
            var state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK,rawState);
            var encoded=NbtUtils.writeBlockState(state).getCompoundOrEmpty("Properties");
            rawState.getCompoundOrEmpty("Properties").forEach((name,value) -> assertEquals(value,encoded.get(name),id.toString()));
            blocks.put(origin.offset(local(row).rotate(turn)),state.rotate(turn));
        }
        return blocks;
    }
}
