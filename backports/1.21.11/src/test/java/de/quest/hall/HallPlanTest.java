package de.quest.hall;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import java.util.UUID;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class HallPlanTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void rotatingAllSixBlueprintsKeepsTheConfirmedEntranceAndTheMaterialBill() {
        for (var kind : HallPlan.Kind.values()) {
            var plan = HallPlan.get(kind);
            var entrance = new BlockPos(20, 74, 31);
            for (var rotation : Rotation.values()) {
                assertEquals(entrance, plan.at(entrance, rotation, plan.entrance()));
                var bounds = plan.bounds(entrance, rotation);
                assertTrue(plan.work().stream().allMatch(work -> bounds.contains(plan.at(entrance, rotation, work.pos()))));
                assertEquals(plan.work().size(), plan.work().stream()
                        .map(work -> plan.at(entrance, rotation, work.pos())).distinct().count());
            }
            for (int phase = 0; phase < 4; phase++) {
                final int section = phase;
                assertEquals(plan.work().stream().filter(r -> r.phase() == section && r.material() != null).count(),
                        HallPlan.finishedParts(kind).cost(phase).values().stream().mapToInt(Integer::intValue).sum());
            }
        }
    }

    @Test void hallSurveyAllowsGrassAtTheExternalCrateAndRechecksSolidObstructions() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var origin = new BlockPos(-233, 73, -9);
        var project = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(),
                plan.version(), origin, Rotation.NONE);
        var world = mock(ServerLevel.class);
        var player = mock(ServerPlayer.class);
        var border = mock(WorldBorder.class);
        var changes = new java.util.HashMap<BlockPos, BlockState>();
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
        when(world.mayInteract(eq(player), any(BlockPos.class))).thenReturn(true);
        when(world.hasChunkAt(any(BlockPos.class))).thenReturn(true);
        when(world.getBlockState(any(BlockPos.class))).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            return changes.getOrDefault(pos, (pos.getY() < origin.getY() - 1 ? Blocks.STONE : Blocks.AIR)
                    .defaultBlockState());
        });

        assertFalse(project.bounds().contains(project.crate()));
        changes.put(project.crate(), Blocks.SHORT_GRASS.defaultBlockState());
        changes.put(project.bounds().min(), Blocks.TALL_GRASS.defaultBlockState());
        var ledger = new HallProjects();
        assertNull(HallConstruction.survey(world, player, ledger, project));

        changes.put(project.crate(), Blocks.CHEST.defaultBlockState());
        assertEquals(new HallConstruction.Obstacle("occupied", project.crate()),
                HallConstruction.survey(world, player, ledger, project));
        changes.remove(project.crate());

        var approach = HallPlan.approach(origin, Rotation.NONE).above();
        changes.put(approach, Blocks.STONE.defaultBlockState());
        assertEquals(new HallConstruction.Obstacle(plan.bounds(origin,Rotation.NONE).contains(approach)?"occupied":"entrance", approach),
                HallConstruction.survey(world, player, ledger, project));
        changes.remove(approach);
        assertNull(HallConstruction.survey(world, player, ledger, project));

        project.doubleCrate = true;
        var rightHalf = project.cratePositions().getLast();
        changes.put(rightHalf, Blocks.CHEST.defaultBlockState());
        assertEquals(new HallConstruction.Obstacle("occupied", rightHalf),
                HallConstruction.survey(world, player, ledger, project));
        changes.put(rightHalf, Blocks.LARGE_FERN.defaultBlockState());
        assertNull(HallConstruction.survey(world, player, ledger, project));
    }

    @Test void constructionUsesContinuousDecksAcrossMultipleClearBays() {
        var walls=HallScaffoldModel.layout(29,27,31,1,1).getFirst();
        var roof=HallScaffoldModel.layout(29,27,31,2,1).getFirst();
        assertTrue(walls.span()>3);
        assertTrue(roof.height()>walls.height());
        var deck=HallScaffoldModel.parts(walls.kind(),walls.height(),walls.span());
        assertTrue(deck.stream().anyMatch(part -> part.y()>=2 && part.dz()>walls.span()-1));
        assertTrue(deck.stream().anyMatch(part -> part.tilt() > 0));
        assertTrue(deck.stream().anyMatch(part -> part.tilt() < 0));
        for (var part : deck) {
            double verticalProjection = -Math.sin(part.tilt())*part.dy();
            double min = part.z()+Math.min(0,verticalProjection);
            double max = part.z()+Math.cos(part.tilt())*part.dz()+Math.max(0,verticalProjection);
            assertTrue(min>=0 && max<=walls.span(),part.toString());
        }
    }

    @Test void loosePlantsAndAllSnowLayersAreClearableButSolidAndFunctionalBlocksAreNot() {
        for (var block : java.util.List.of(Blocks.AIR, Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN, Blocks.SNOW,
                Blocks.POPPY, Blocks.SUNFLOWER, Blocks.DEAD_BUSH, Blocks.LEAF_LITTER, Blocks.PINK_PETALS, Blocks.TALL_DRY_GRASS))
            assertTrue(HallConstruction.clearable(block.defaultBlockState()), block.toString());
        for (var block : java.util.List.of(Blocks.CHEST, Blocks.STONE, Blocks.WHEAT, Blocks.WATER, Blocks.SNOW_BLOCK,
                Blocks.OAK_SAPLING, Blocks.PITCHER_PLANT, Blocks.POTTED_POPPY, Blocks.SWEET_BERRY_BUSH))
            assertFalse(HallConstruction.clearable(block.defaultBlockState()), block.toString());
        var layers = net.minecraft.world.level.block.SnowLayerBlock.LAYERS;
        for (int count : layers.getPossibleValues())
            assertTrue(HallConstruction.clearable(Blocks.SNOW.defaultBlockState().setValue(layers,count)));
        var playerPosition = new net.minecraft.core.BlockPos(81,63,-33);
        var marks = new net.minecraft.nbt.CompoundTag();
        marks.putBoolean(Long.toString(playerPosition.asLong()),true);
        assertTrue(ConstructionSnow.contains(marks,playerPosition));
        assertFalse(ConstructionSnow.contains(marks,playerPosition.east()));
        assertFalse(ConstructionSnow.contains(null,playerPosition));
    }

    @Test void doubleChestsRotateTogetherAndLegacySavesKeepTheirOriginalCrate() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var origin = new BlockPos(-232, 73, -15);
        for (var rotation : Rotation.values()) {
            var bounds = plan.bounds(origin, rotation);
            for (boolean attached : List.of(false, true)) {
                var chest = plan.chest(origin, rotation, attached);
                assertEquals(chest.getFirst().relative(rotation.rotate(Direction.EAST)), chest.getLast());
                assertTrue(chest.stream().noneMatch(bounds::contains));
                assertFalse(chest.contains(HallPlan.approach(origin, rotation).below()));
                assertEquals(attached ? plan.crate(origin, rotation) : origin.offset(new BlockPos(3, -1, -1-plan.entrance().getZ()).rotate(rotation)),
                        chest.getFirst());
            }
        }
        var ledger = new HallProjects();
        var oldSite = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(), plan.version(),
                origin, Rotation.NONE);
        var site = new HallProjects.Project(UUID.randomUUID(), oldSite.owner, plan.kind(), plan.version(),
                origin, Rotation.CLOCKWISE_90);
        site.doubleCrate = true;
        ledger.add(oldSite);
        ledger.add(site);
        var restored = HallProjects.read(ledger.write());
        assertEquals(List.of(plan.crate(origin, Rotation.NONE)), restored.project(oldSite.id).cratePositions());
        assertEquals(plan.chest(origin, Rotation.CLOCKWISE_90, false), restored.project(site.id).cratePositions());
    }

    @Test void everyBuilderChestStateUsesBlockAtlasSprites() throws Exception {
        var states = asset("blockstates/builder_crate.json").getAsJsonObject("variants");
        assertEquals(12, states.size());
        for (String facing : List.of("north", "east", "south", "west")) {
            for (String type : List.of("single", "left", "right")) {
                String model = states.getAsJsonObject("facing=" + facing + ",type=" + type).get("model").getAsString();
                assertTrue(model.startsWith("village-quest:block/"));
                var textures = asset("models/" + model.substring("village-quest:".length()) + ".json")
                        .getAsJsonObject("textures");
                for (var texture : textures.entrySet())
                    assertTrue(texture.getValue().getAsString().contains(":block/"), texture.toString());
            }
        }
    }

    private static JsonObject asset(String path) throws Exception {
        try (var stream = HallPlanTest.class.getResourceAsStream("/assets/village-quest/" + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test void evenAWingNeedsPaidFoundationsBeforeItsRoof() {
        var plan = HallPlan.get(HallPlan.Kind.MASTERS);
        assertFalse(plan.cost(0).isEmpty());
        assertFalse(plan.cost(2).isEmpty());
        assertTrue(plan.end(0) < plan.end(1));
        assertTrue(plan.end(1) < plan.end(2));
        assertTrue(plan.end(2) < plan.end(3));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"previous", "unreleased_31", "unreleased_32"})
    void pinnedProjectsKeepTheirExactPriorWorkOrderAndReceipts(String folder) throws Exception {
        for (var kind : HallPlan.Kind.values()) {
            byte[] bytes;
            try (var stream = HallPlan.class.getResourceAsStream("/data/village-quest/construction/" + folder + "/" + kind.id() + ".json")) {
                bytes = stream.readAllBytes();
            }
            String hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
            var project = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), kind, hash, BlockPos.ZERO, Rotation.NONE);
            var ledger = new HallProjects();
            ledger.add(project);
            var restored = HallProjects.read(ledger.write()).project(project.id);
            assertNotEquals(HallPlan.get(kind).version(), hash);
            assertTrue(restored.current());
            assertEquals(hash, restored.plan().version());
            assertNull(HallPlan.forVersion(kind, "unknown"));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "95a358e43e39ef3ffab864c31ae43def7be449058dfe8e024be9520d1463abf6,389,2123,755,543",
            "63a327e81815e55ee6b1fde55144013613625c83629d92182c8d2f68c1d9e1b9,401,2473,884,653",
            "49091e2615aaf50ece8e5391386e62e435aec1d6d88d1bfff04473538e84b315,401,2260,1098,709"
    })
    void theFormerGreatHallKeepsItsPhaseBillAndDeliveryReceipt(String formerVersion, int earth, int masonry, int roof, int interior) {
        var kind = HallPlan.Kind.GREAT_HALL;
        var former = HallPlan.forVersion(kind, formerVersion);
        assertNotNull(former);
        assertNotEquals(formerVersion, HallPlan.get(kind).version());
        assertEquals(new BlockPos(14,1,0), former.entrance());
        assertEquals(new BlockPos(29,27,31), former.size());
        assertEquals(List.of(new BlockPos(11,4,25)), former.exhibits());
        assertEquals(new BlockPos(14,5,26), former.memoryStone());
        assertEquals(List.of(earth, masonry, roof, interior), former.costs().stream()
                .map(cost -> cost.values().stream().mapToInt(Integer::intValue).sum()).toList());

        var project = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), kind, formerVersion,
                BlockPos.ZERO, Rotation.CLOCKWISE_90);
        var bricks = Identifier.withDefaultNamespace("stone_bricks");
        assertTrue(project.accept(1, bricks, 7));
        var ledger = new HallProjects();
        ledger.add(project);
        var restored = HallProjects.read(ledger.write()).project(project.id);
        assertTrue(restored.current());
        assertEquals(former.work(), restored.plan().work());
        assertEquals(1, restored.receipt);
        assertEquals(7, restored.delivered(0, bricks));
        assertEquals(project.remaining(bricks), restored.remaining(bricks));
    }

    @Test void greatHallPreviewAndConstructionReadTheSameBlockStates() throws Exception {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var anchor = new BlockPos(14, 5, 27);
        assertEquals(anchor, plan.memoryStone());
        for (int above = 1; above <= 3; above++) {
            var clear = anchor.above(above);
            assertTrue(plan.work().stream().noneMatch(work -> work.pos().equals(clear)), clear::toShortString);
        }
        try (var input = HallPlanTest.class.getResourceAsStream("/data/village-quest/structure/hall/great_hall.nbt")) {
            assertNotNull(input);
            var structure = net.minecraft.nbt.NbtIo.readCompressed(input, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var size = structure.getListOrEmpty("size");
            assertEquals(plan.size(), new BlockPos(size.getIntOr(0, -1), size.getIntOr(1, -1), size.getIntOr(2, -1)));
            var palette = structure.getListOrEmpty("palette");
            var present = new java.util.HashMap<BlockPos, net.minecraft.nbt.CompoundTag>();
            for (var raw : structure.getListOrEmpty("blocks")) {
                var row = (net.minecraft.nbt.CompoundTag) raw;
                var state = palette.getCompoundOrEmpty(row.getIntOr("state", -1));
                if (state.getStringOr("Name", "").equals("minecraft:air")) continue;
                var xyz = row.getListOrEmpty("pos");
                var pos = new BlockPos(xyz.getIntOr(0, -1), xyz.getIntOr(1, -1), xyz.getIntOr(2, -1));
                assertNull(present.put(pos, state), pos::toShortString);
            }
            for (var work : plan.work()) {
                var state = present.remove(work.pos());
                assertNotNull(state, work.pos()::toShortString);
                assertEquals(work.block().toString(), state.getStringOr("Name", ""));
                var props = state.getCompoundOrEmpty("Properties");
                assertEquals(work.properties().keySet(), props.keySet());
                work.properties().forEach((name, value) -> assertEquals(value, props.getStringOr(name, "")));
            }
            assertTrue(present.isEmpty());
        }
    }

    @Test void qa7StairsAndOldExhibitsKeepTheirVersionedCoordinates() {
        var kind = HallPlan.Kind.GREAT_HALL;
        var old = HallPlan.forVersion(kind,"3db20b5b4899c24c1ecf87a8c3ecbd1da736647990a50670b9ad6724b1fe282b");
        var next = HallPlan.get(kind);
        assertNotNull(old);
        assertTrue(old.rawBudget());
        assertEquals(256,old.cost(0).get(Identifier.withDefaultNamespace("cobblestone")));
        assertEquals(List.of(new BlockPos(11,4,25)),old.exhibits());
        assertEquals(32,next.size().getZ());
        assertEquals(13,next.work().stream().filter(work -> work.pos().getZ()==0 && work.pos().getY()==0
                && work.block().getPath().equals("stone_brick_stairs")).count());
        for (var rotation : Rotation.values()) {
            assertEquals(old.at(BlockPos.ZERO,rotation,old.memoryStone()),next.at(BlockPos.ZERO,rotation,next.memoryStone()));
            for (int z=15;z<=17;z++) for (int y=3;y<=4;y++) for (int x : new int[]{5,23}) {
                var cell=new BlockPos(x,y,z);
                assertTrue(next.work().stream().noneMatch(work -> work.pos().equals(cell)));
            }
        }
        for (var wing : HallPlan.Kind.values()) {
            var plan=HallPlan.get(wing);
            for (var slot : plan.exhibits()) {
                assertTrue(plan.exhibits().contains(new BlockPos(plan.size().getX()-1-slot.getX(),slot.getY(),slot.getZ())));
                assertTrue(plan.work().stream().noneMatch(work -> work.pos().equals(slot.above()) || work.pos().equals(slot.above(2))));
            }
        }
    }

    @Test void allRotationsPlaceEveryAttachmentAfterItsSupport() {
        for (var kind : HallPlan.Kind.values()) {
            var plan = HallPlan.get(kind);
            for (var rotation : Rotation.values()) {
                var world = mock(net.minecraft.world.level.LevelReader.class);
                var placed = new java.util.HashMap<BlockPos, BlockState>();
                when(world.getBlockState(any(BlockPos.class))).thenAnswer(call ->
                        placed.getOrDefault(call.getArgument(0), Blocks.AIR.defaultBlockState()));
                for (var work : plan.work()) {
                    if (!work.block().getNamespace().equals("minecraft")) continue;
                    var pos = plan.at(BlockPos.ZERO, rotation, work.pos());
                    var state = work.state(rotation);
                    if (state.is(Blocks.LANTERN) || state.is(Blocks.SOUL_LANTERN) || state.getBlock() instanceof net.minecraft.world.level.block.WallBannerBlock
                            || kind == HallPlan.Kind.GREAT_HALL && (state.getBlock() instanceof CandleBlock || state.is(Blocks.AMETHYST_CLUSTER)))
                        assertTrue(state.canSurvive(world, pos), () -> kind + " " + work.pos() + " " + state);
                    placed.put(pos, state);
                }
            }
        }
    }

    @Test void mixedDeliveryValidatesBeforeCreditingAndReplaysOnce() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var p = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(), plan.version(), BlockPos.ZERO, Rotation.NONE);
        var items = plan.costs().stream().flatMap(phase -> phase.keySet().stream()).distinct().limit(2).toList();
        var first = items.getFirst();
        var second = items.getLast();
        assertFalse(p.accept(1, java.util.Map.of(HallMaterialBudget.example(first), 1,
                HallMaterialBudget.example(second), p.remaining(second) + 1)));
        assertEquals(0, p.delivered(0, first));
        var batch = java.util.Map.of(HallMaterialBudget.example(first), 1, HallMaterialBudget.example(second), 1);
        assertTrue(p.accept(1, batch));
        assertTrue(p.accept(1, batch));
        assertEquals(1, java.util.stream.IntStream.range(0,4).map(phase -> p.delivered(phase, first)).sum());
        assertEquals(1, java.util.stream.IntStream.range(0,4).map(phase -> p.delivered(phase, second)).sum());
        assertEquals(0, p.done);
    }

    @Test void savedDeliveryReceiptsRejectGapsOversupplyAndDoubleCredit() {
        var plan = HallPlan.finishedParts(HallPlan.Kind.GREAT_HALL);
        var ledger = new HallProjects();
        var id = UUID.randomUUID();
        var owner = UUID.randomUUID();
        var project = new HallProjects.Project(id, owner, plan.kind(), plan.version(), BlockPos.ZERO, Rotation.NONE);
        ledger.add(project);
        var material = plan.work().getFirst().material();
        int initial = project.remaining(material);
        assertFalse(project.accept(2, material, 1));
        assertFalse(project.accept(1, material, initial + 1));
        assertTrue(project.accept(1, material, 3));
        var saved = HallProjects.read(ledger.write()).project(id);
        assertEquals(owner, saved.owner);
        assertTrue(saved.accept(1, material, 3));
        assertEquals(initial - 3, saved.remaining(material));
        assertEquals(2, saved.refundable(1).get(material));
        assertFalse(saved.accept(2, Identifier.withDefaultNamespace("diamond"), 1));
        saved.refund.putAll(saved.refundable(1));
        saved.mode = HallProjects.Mode.CANCELED;
        assertTrue(saved.reimburse(2, material, 2));
        assertTrue(saved.reimburse(2, material, 2));
        assertFalse(saved.reimburse(3, material, 2));
        assertTrue(saved.refund.isEmpty());
    }

    @Test void fundingFillsEarlierSectionsFirstAndCorruptLedgersRemainReadOnly() {
        var plan = HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var project = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), plan.kind(), plan.version(),
                new BlockPos(-17,78,35), Rotation.CLOCKWISE_90);
        var material = Identifier.withDefaultNamespace("cobblestone");
        int firstSection = plan.cost(0).get(material);
        assertTrue(project.accept(1, material, firstSection + 1));
        assertEquals(firstSection, project.delivered(0, material));
        assertEquals(1, project.delivered(1, material));
        assertEquals(plan.cost(0).size() == 1, project.funded(0));
        var unreadable = new net.minecraft.nbt.CompoundTag();
        unreadable.putInt("schema", 6);
        var recovered = HallProjects.read(unreadable);
        assertFalse(recovered.readable());
        assertEquals(unreadable, recovered.write());
        assertThrows(IllegalStateException.class, () -> recovered.add(project));
    }

    @Test void stableExhibitsFitTheirWingsAndThirtyEarnedMilestonesReachFourRungs() {
        var ids = HallExhibits.all().stream().map(HallExhibits.Exhibit::id).toList();
        var slots = new java.util.HashSet<String>();
        for (var kind : HallPlan.Kind.values()) {
            assertTrue(HallExhibits.wing(kind).size() <= HallPlan.get(kind).exhibits().size(), kind.id());
            for (var exhibit : HallExhibits.wing(kind)) {
                assertTrue(slots.add(exhibit.id()), exhibit.id());
                assertEquals(kind, exhibit.wing());
            }
        }
        assertEquals(java.util.Set.copyOf(ids), slots);
        assertEquals(30, HallExhibits.target().size());
        assertTrue(slots.containsAll(HallExhibits.target()));
        assertEquals(0, HallGallery.rank(7, 30));
        assertEquals(1, HallGallery.rank(8, 30));
        assertEquals(2, HallGallery.rank(15, 30));
        assertEquals(3, HallGallery.rank(23, 30));
        assertEquals(4, HallGallery.rank(30, 30));
    }

    @Test void memoryStoneStagesUseTheSameBoundariesAsTheDisplayedPercentage() {
        for (int percent : new int[]{0, 24, 25, 49, 50, 74, 75, 99, 100}) {
            assertEquals(percent, HallGallery.percent(percent, 100));
            assertEquals(percent / 25, HallGallery.rank(percent, 100));
        }
        assertEquals(26, HallGallery.percent(8, 30));
        assertEquals(96, HallGallery.percent(29, 30));
    }
}
