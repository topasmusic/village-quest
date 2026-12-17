package de.quest.ferry;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** The four pieces of a ferry road are generated together by native Overworld chunk decoration. */
final class FerryTrialStructure extends Structure {
    static final Identifier ID = FerrySites.id("ferry_trial/v1");
    static final Identifier PRODUCTION = FerrySites.id("ferry_road/v2");
    static final Identifier APPROACH = FerrySites.id("ferry_trial/anlauf");
    static final Identifier PRODUCTION_APPROACH = FerrySites.id("ferry_road/v2/approach");
    static final int SPACING = 14;
    private static final MapCodec<FerryTrialStructure> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(settingsCodec(instance),
                    Codec.intRange(1, 2).optionalFieldOf("template_revision", 1).forGetter(value -> value.revision))
                    .apply(instance, FerryTrialStructure::new));
    private static final StructureType<FerryTrialStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE = Piece::new;
    private static final List<Integer> CROSS_SECTIONS = List.of(0, -16, 16, -32, 32, -48, 48);
    private static final List<Integer> INN_OFFSETS = List.of(30, -42, 44, -56);
    private static final List<Integer> VAULT_OFFSETS = List.of(-20, 0, -36, 20, -52);
    private static final int CELL_EDGE = 106;

    record Planned(Identifier template, BlockPos origin, Rotation rotation) {}
    record Surface(int height, boolean wet, boolean water) {}
    private record Crossing(int near, int far, int z, int water) {}
    interface Terrain { Surface sample(BlockPos position); }

    private final int revision;

    private FerryTrialStructure(StructureSettings settings, int revision) {
        super(settings);
        this.revision = revision;
    }

    static void register() {
        Registry.register(BuiltInRegistries.STRUCTURE_TYPE, ID, TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_PIECE, ID, PIECE);
    }

    @Override public StructureType<?> type() {
        return TYPE;
    }

    @Override
    public StructureStart generate(Holder<Structure> self, ResourceKey<Level> dimension, HolderGetter.Provider registries,
                                   ChunkGenerator generator, BiomeSource biomes, Climate.Sampler sampler, RandomState random,
                                   StructureTemplateManager templates, long seed, ChunkPos chunk,
                                   LevelHeightAccessor height, Predicate<Holder<Biome>> validBiome) {
        if (!dimension.equals(Level.OVERWORLD) || !(generator instanceof NoiseBasedChunkGenerator)
                || revision != 2) return null;
        return super.generate(self, dimension, registries, generator, biomes, sampler, random, templates,
                seed, chunk, height, validBiome);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        var start = new BlockPos(context.chunkPos().getMinBlockX(), 0, context.chunkPos().getMinBlockZ());
        var cached = new java.util.HashMap<Long, Surface>();
        var plan = plan(start, context.heightAccessor().getMinY(), context.heightAccessor().getMaxY(),
                pos -> cached.computeIfAbsent(pos.asLong(), ignored -> surface(context, pos)), revision);
        if (plan.isEmpty()) return Optional.empty();
        var pieces = new ArrayList<Piece>();
        for (var item : plan) {
            var template = context.structureTemplateManager().get(item.template()).orElse(null);
            if (template == null || template.getSize().getX() > 64 || template.getSize().getY() > 32
                    || template.getSize().getZ() > 64) return Optional.empty();
            pieces.add(new Piece(context.structureTemplateManager(), item));
        }
        return Optional.of(new GenerationStub(plan.getFirst().origin(), builder -> pieces.forEach(builder::addPiece)));
    }

    private static Surface surface(GenerationContext context, BlockPos pos) {
        var height = context.heightAccessor();
        var column = context.chunkGenerator().getBaseColumn(pos.getX(), pos.getZ(), height, context.randomState());
        return surface(column, height);
    }

    static Surface surface(NoiseColumn column, LevelHeightAccessor height) {
        // The undecorated column is the evidence. The two heightmap queries don't describe its fluid.
        for (int y = Math.min(height.getMaxY(), column.topBlockY()); y >= height.getMinY(); y--) {
            if (column.isEmpty(y)) continue;
            if (column.isSolid(y)) return new Surface(y, false, false);
            var block = column.getBlock(y);
            var fluid = block.getFluidState();
            return new Surface(y, !fluid.isEmpty(), fluid.is(Fluids.WATER));
        }
        return new Surface(height.getMinY() - 1, true, false);
    }

    static List<Planned> plan(BlockPos start, int minY, int maxY, Terrain terrain) {
        return plan(start, minY, maxY, terrain, 1);
    }

    static List<Planned> plan(BlockPos start, int minY, int maxY, Terrain terrain, int revision) {
        for (var rotation : Rotation.values()) {
            for (int z : CROSS_SECTIONS) {
                for (var crossing : crossings(start, terrain, rotation, z)) {
                    var sites = fit(start, terrain, rotation, crossing, minY, maxY, revision);
                    if (!sites.isEmpty()) return sites;
                }
            }
        }
        return List.of();
    }

    private static List<Crossing> crossings(BlockPos start, Terrain terrain, Rotation rotation, int z) {
        var crossings = new ArrayList<Crossing>();
        int near = Integer.MIN_VALUE;
        int water = Integer.MIN_VALUE;
        int nearHeight = 0;
        for (int x = -56; x <= 48; x += 8) {
            var sample = terrain.sample(offset(start, rotation, x, z));
            if (sample.water()) {
                if (water == Integer.MIN_VALUE) water = sample.height();
            } else {
                if (!sample.wet() && near != Integer.MIN_VALUE && water != Integer.MIN_VALUE
                        && x - near <= 64 && Math.abs(sample.height() - water) <= 9 && Math.abs(nearHeight - water) <= 9)
                    crossings.add(new Crossing(near, x, z, water));
                near = sample.wet() ? Integer.MIN_VALUE : x;
                nearHeight = sample.height();
                water = Integer.MIN_VALUE;
            }
        }
        return crossings;
    }

    private static List<Planned> fit(BlockPos start, Terrain terrain, Rotation rotation, Crossing crossing, int minY, int maxY, int revision) {
        int tollX = crossing.near() - 25;
        int tollZ = crossing.z() - 14;
        var ruin = offset(start, rotation, tollX, tollZ);
        var tollGround = terrain.sample(offset(ruin, rotation, 10, 1));
        int bank = tollGround.height();
        int subdivisions = revision == 2 ? 4 : 2;
        if (tollGround.wet() || bank < minY + 4 || bank + 16 >= maxY || Math.abs(bank - crossing.water()) > 10
                || !dryFootprint(terrain, ruin, rotation, 24, 24, bank, 5, 4, subdivisions)) return List.of();
        BlockPos inn = null;
        for (int delta : INN_OFFSETS) {
            int x = tollX - 9;
            int z = tollZ + delta;
            if (!inCell(x, z, 31, 27)) continue;
            var trial = offset(start, rotation, x, z);
            var courtyard = terrain.sample(offset(trial, rotation, 8, 1));
            if (!courtyard.wet() && courtyard.height() + 20 < maxY
                    && dryFootprint(terrain, trial, rotation, 31, 27, courtyard.height(), 6, 6, subdivisions)) {
                inn = trial.atY(courtyard.height() - 4);
                break;
            }
        }
        if (inn == null) return List.of();
        for (int delta : VAULT_OFFSETS) {
            int x = crossing.far() + 1;
            int z = crossing.z() + delta;
            if (!inCell(x, z - 26, 60, 87)) continue;
            var vault = offset(start, rotation, x, z);
            var trail = terrain.sample(offset(vault, rotation, 30, -26));
            int surface = trail.height();
            if (trail.wet() || surface - 24 < minY + 5 || surface + 4 >= maxY
                    || !dryFootprint(terrain, vault, rotation, 60, 61, surface, 12, 21, subdivisions)
                    || !dryFootprint(terrain, offset(vault, rotation, 27, -26), rotation, 6, 26, surface, 7, 3, 2))
                continue;
            if (revision == 2 && !clearEntry(terrain, vault, rotation, surface)) continue;
            return List.of(new Planned(revision == 2 ? PRODUCTION_APPROACH : APPROACH, offset(vault, rotation, 11, -25).atY(surface - 24), rotation),
                    new Planned(FerrySites.template("ruin", revision), ruin.atY(bank), rotation),
                    new Planned(FerrySites.template("inn", revision), inn, rotation),
                    new Planned(FerrySites.template("vault", revision), vault.atY(surface - 24), rotation));
        }
        return List.of();
    }

    private static boolean clearEntry(Terrain terrain, BlockPos vault, Rotation rotation, int surface) {
        // Every fourth stair row and all three cross-sections stay covered by the authored headroom.
        for (int z = -26; z <= 0; z += 4) {
            for (int x : new int[]{27, 30, 33}) {
                var sample = terrain.sample(offset(vault, rotation, x, z));
                if (sample.wet() || sample.height() < surface - 6 || sample.height() > surface + 4)
                    return false;
            }
        }
        return true;
    }

    private static boolean inCell(int x, int z, int width, int depth) {
        return x >= -CELL_EDGE && z >= -CELL_EDGE && x + width <= CELL_EDGE && z + depth <= CELL_EDGE;
    }

    private static boolean dryFootprint(Terrain terrain, BlockPos footprint, Rotation rotation, int width, int depth,
                                        int surface, int below, int above, int subdivisions) {
        for (int x = 0; x <= subdivisions; x++) {
            for (int z = 0; z <= subdivisions; z++) {
                var sample = terrain.sample(offset(footprint, rotation, x * width / subdivisions, z * depth / subdivisions));
                if (sample.wet() || sample.height() < surface - below || sample.height() > surface + above) return false;
            }
        }
        return true;
    }

    static BlockPos offset(BlockPos origin, Rotation rotation, int x, int z) {
        return origin.offset(new BlockPos(x, 0, z).rotate(rotation));
    }

    static final class Piece extends TemplateStructurePiece {
        Piece(StructureTemplateManager manager, Planned plan) {
            super(PIECE, 0, manager, plan.template(), plan.template().toString(), settings(plan.rotation()), plan.origin());
        }

        Piece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE, tag, context.structureTemplateManager(), ignored -> settings(readRotation(tag)));
        }

        private static Rotation readRotation(CompoundTag tag) {
            return Rotation.valueOf(tag.getStringOr("Rotation", ""));
        }

        private static StructurePlaceSettings settings(Rotation rotation) {
            return new StructurePlaceSettings().setRotation(rotation).setIgnoreEntities(true)
                    .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        }

        Identifier resource() { return makeTemplateLocation(); }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            super.addAdditionalSaveData(context, tag);
            tag.putString("Rotation", placeSettings().getRotation().name());
        }

        @Override
        public void postProcess(WorldGenLevel world, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox bounds, ChunkPos chunk, BlockPos pivot) {
            ServerLevel level = world.getLevel();
            if (level.dimension().equals(Level.OVERWORLD) && resource().getPath().startsWith("ferry_road/v2/"))
                template.placeInWorld(world, templatePosition(), pivot, placeSettings().copy().setBoundingBox(bounds),
                        random, Block.UPDATE_CLIENTS);
        }

        @Override
        protected void handleDataMarker(String marker, BlockPos pos, ServerLevelAccessor world,
                                        RandomSource random, BoundingBox bounds) {}
    }
}
