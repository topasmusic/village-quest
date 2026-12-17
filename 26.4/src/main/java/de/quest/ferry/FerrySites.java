package de.quest.ferry;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Site certificates attest earlier real placements and never authorize a terrain write. */
final class FerrySites {
    static final Identifier ROAD_STRUCTURE = id("ferry_road/v1");
    static final Identifier CERTIFICATES = id("ferry_road_v1");
    static final List<String> KINDS = List.of("ruin", "inn", "vault");
    static final int MAX_REFERENCES = 16;

    record Site(String road, String kind, BlockPos origin, Rotation rotation) {}
    enum FabricState { INTACT, DAMAGED, UNLOADED }
    private record Witness(BlockPos offset, Block block) {
        BlockPos position(Site site) { return site.origin().offset(offset.rotate(site.rotation())); }
    }
    private static final class Clues {
        private static final Witness RUIN_CLUE = new Witness(new BlockPos(4, 2, 13), Blocks.CHISELED_POLISHED_BLACKSTONE);
        private static final Witness INN_CLUE = new Witness(new BlockPos(23, 4, 9), Blocks.POLISHED_ANDESITE);
        private static final Witness VAULT_CLUE = new Witness(new BlockPos(30, 3, 55), Blocks.DARK_OAK_PLANKS);
        private static final Witness INN_V2_CLUE = new Witness(INN_CLUE.offset(), Blocks.CHISELED_TUFF);
        private static final Witness VAULT_V2_CLUE = new Witness(VAULT_CLUE.offset(), Blocks.CHISELED_TUFF);
    }

    private FerrySites() {}

    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("village-quest", path);
    }

    static Identifier template(String kind) {
        return template(kind, 1);
    }

    static Identifier template(String kind, int revision) {
        return id("ferry_road/v" + revision + "/" + kind);
    }

    static int revision(String road) {
        return road.startsWith("overworld-v2-") ? 2 : 1;
    }

    static String roadId(ChunkPos start) {
        return roadId(start, 1);
    }

    static String roadId(ChunkPos start, int revision) {
        return "overworld-v" + revision + "-" + start.x() + "_" + start.z();
    }

    static BoundingBox bounds(StructureTemplate template, Site site) {
        return template.getBoundingBox(site.origin(), site.rotation(), BlockPos.ZERO,
                net.minecraft.world.level.block.Mirror.NONE);
    }

    static boolean loaded(ServerLevel world, BoundingBox box) {
        if (world.isOutsideBuildHeight(box.minY()) || world.isOutsideBuildHeight(box.maxY())
                || !world.getWorldBorder().isWithinBounds(new BlockPos(box.minX(), box.minY(), box.minZ()))
                || !world.getWorldBorder().isWithinBounds(new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) return false;
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++)
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++)
                if (world.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    static Optional<Site> naturalAt(ServerLevel world, BlockPos hit) {
        if (!world.dimension().equals(Level.OVERWORLD)) return Optional.empty();
        var type = world.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(ROAD_STRUCTURE);
        if (type == null) return Optional.empty();
        var chunk = world.getChunkSource().getChunkNow(hit.getX() >> 4, hit.getZ() >> 4);
        if (chunk == null) return Optional.empty();
        var refs = chunk.getReferencesForStructure(type);
        if (refs.isEmpty() || refs.size() > MAX_REFERENCES) return Optional.empty();
        Site matching = null;
        List<Site> proof = List.of();
        for (long reference : refs) {
            var startPos = ChunkPos.unpack(reference);
            var startChunk = world.getChunkSource().getChunkNow(startPos.x(), startPos.z());
            if (startChunk == null) continue;
            var start = startChunk.getStartForStructure(type);
            if (start == null || start.getPieces().isEmpty() || !startPos.equals(start.getChunkPos())
                    || start.getPieces().size() != KINDS.size()) continue;
            String road = roadId(startPos);
            var sites = new ArrayList<Site>(KINDS.size());
            for (var piece : start.getPieces()) {
                if (!(piece instanceof PoolElementStructurePiece element) || element.getElement().getClass() != SinglePoolElement.class)
                    break;
                var pool = (SinglePoolElement) element.getElement();
                String kind = namedKind(pool);
                if (kind.isEmpty() || sites.stream().anyMatch(site -> site.kind().equals(kind))) break;
                var site = new Site(road, kind, element.getPosition().immutable(), element.getRotation());
                var template = world.getStructureTemplateManager().get(template(kind)).orElse(null);
                if (template == null || !element.getBoundingBox().equals(bounds(template, site))) break;
                sites.add(site);
            }
            if (sites.size() != KINDS.size()) continue;
            var row = certificate(world, road);
            if (!row.isEmpty() && !matchesCertificate(row, world, sites)) continue;
            if (row.isEmpty() && !validGeometry(world, sites)) continue;
            for (var site : sites) {
                if (!matchesAnchor(site, hit)) continue;
                if (matching != null) return Optional.empty();
                matching = site;
                if (row.isEmpty()) proof = sites;
            }
        }
        if (matching != null && !proof.isEmpty() && !certify(world, proof)) return Optional.empty();
        return Optional.ofNullable(matching);
    }

    private static String namedKind(SinglePoolElement pool) {
        try {
            var name = pool.getTemplateLocation();
            return KINDS.stream().filter(kind -> template(kind).equals(name)).findFirst().orElse("");
        } catch (IllegalStateException inlineTemplate) {
            return "";
        }
    }

    static boolean validGeometry(ServerLevel world, List<Site> sites) {
        return placementBounds(world, sites).size() == KINDS.size();
    }

    static boolean checkedPlacement(ServerLevel world, List<Site> sites) {
        var boxes = placementBounds(world, sites);
        return boxes.size() == KINDS.size() && boxes.stream().allMatch(box -> loaded(world, box))
                && sites.stream().allMatch(site -> survivingFabric(world, site)
                    && FerryEvidence.required().stream().filter(evidence -> evidence.site.equals(site.kind()))
                        .allMatch(evidence -> evidence.present(world, site)));
    }

    private static List<BoundingBox> placementBounds(ServerLevel world, List<Site> sites) {
        if (sites.size() != KINDS.size() || sites.stream().map(Site::kind).distinct().count() != KINDS.size())
            return List.of();
        var boxes = new ArrayList<BoundingBox>();
        for (var site : sites) {
            if (!KINDS.contains(site.kind()) || !site.road().equals(sites.getFirst().road())) return List.of();
            var template = world.getStructureTemplateManager().get(template(site.kind(), revision(site.road()))).orElse(null);
            if (template == null) return List.of();
            var size = template.getSize();
            if (size.getX() > 64 || size.getY() > 32 || size.getZ() > 64) return List.of();
            var box = bounds(template, site);
            if (world.isOutsideBuildHeight(box.minY()) || world.isOutsideBuildHeight(box.maxY())
                    || !world.getWorldBorder().isWithinBounds(new BlockPos(box.minX(), box.minY(), box.minZ()))
                    || !world.getWorldBorder().isWithinBounds(new BlockPos(box.maxX(), box.maxY(), box.maxZ()))
                    || boxes.stream().anyMatch(box::intersects)) return List.of();
            boxes.add(box);
        }
        return boxes;
    }

    static boolean possibleAlternate(BlockState state) {
        return state.is(Clues.RUIN_CLUE.block()) || state.is(Clues.INN_CLUE.block()) || state.is(Clues.VAULT_CLUE.block()) || state.is(Blocks.CHISELED_TUFF);
    }

    static boolean matchesAnchor(Site site, BlockPos pos) {
        return FerryEvidence.at(site, pos).isPresent() || alternateAnchor(site, pos);
    }

    static boolean alternateAnchor(Site site, BlockPos pos) {
        var witness = alternate(site);
        return witness != null && witness.position(site).equals(pos);
    }

    static Optional<FerryEvidence> missingAtAlternate(ServerLevel world, Site site, BlockPos pos) {
        if (!alternateAnchor(site, pos) || !survivingFabric(world, site)) return Optional.empty();
        return FerryEvidence.required().stream().filter(evidence -> evidence.site.equals(site.kind())
                && evidence.loaded(world, site) && !evidence.present(world, site)).findFirst();
    }

    private static Witness alternate(Site site) {
        boolean modern = revision(site.road()) == 2;
        return switch (site.kind()) {
            case "ruin" -> Clues.RUIN_CLUE;
            case "inn" -> modern ? Clues.INN_V2_CLUE : Clues.INN_CLUE;
            case "vault" -> modern ? Clues.VAULT_V2_CLUE : Clues.VAULT_CLUE;
            default -> null;
        };
    }

    static boolean survivingFabric(ServerLevel world, Site site) {
        return fabricState(world, site) == FabricState.INTACT;
    }

    static FabricState fabricState(ServerLevel world, Site site) {
        var witness = alternate(site);
        if (witness == null) return FabricState.DAMAGED;
        var support = switch (site.kind()) {
            case "ruin" -> new Witness(new BlockPos(6, 0, 13), Blocks.MOSSY_STONE_BRICKS);
            case "inn" -> new Witness(new BlockPos(8, 4, 1), Blocks.SPRUCE_PLANKS);
            case "vault" -> new Witness(new BlockPos(30, 0, 1), Blocks.POLISHED_ANDESITE);
            default -> throw new IllegalStateException("Unknown ferry site " + site.kind());
        };
        var clueState = witnessState(world, site, witness);
        var supportState = witnessState(world, site, support);
        if (clueState == FabricState.DAMAGED || supportState == FabricState.DAMAGED) return FabricState.DAMAGED;
        if (clueState == FabricState.UNLOADED || supportState == FabricState.UNLOADED) return FabricState.UNLOADED;
        return FabricState.INTACT;
    }

    private static FabricState witnessState(ServerLevel world, Site site, Witness witness) {
        var pos = witness.position(site);
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return FabricState.UNLOADED;
        return chunk.getBlockState(pos).is(witness.block()) ? FabricState.INTACT : FabricState.DAMAGED;
    }

    static CompoundTag certificate(ServerLevel world, String road) {
        var storage = world.getServer().getCommandStorage();
        return storage == null ? new CompoundTag() : storage.get(CERTIFICATES).getCompoundOrEmpty(road);
    }

    static boolean certify(ServerLevel world, List<Site> sites) {
        String road = sites.getFirst().road();
        var storage = world.getServer().getCommandStorage();
        if (storage == null) return false;
        var existing = storage.get(CERTIFICATES);
        if (existing.contains(road)) return matchesCertificate(existing.getCompoundOrEmpty(road), world, sites);
        var root = existing.copy();
        var row = new CompoundTag();
        row.putInt("revision", revision(road));
        row.putString("dimension", world.dimension().identifier().toString());
        for (var site : sites) {
            var location = new CompoundTag();
            location.putLong("origin", site.origin().asLong());
            location.putString("rotation", site.rotation().name().toLowerCase(Locale.ROOT));
            row.put(site.kind(), location);
        }
        root.put(road, row);
        storage.set(CERTIFICATES, root);
        return true;
    }

    static Optional<Site> recordedSite(CompoundTag row, String road, String kind) {
        if (row.getIntOr("revision", 0) != revision(road) || !KINDS.contains(kind)) return Optional.empty();
        var location = row.getCompoundOrEmpty(kind);
        var packed = location.getLong("origin");
        if (packed.isEmpty()) return Optional.empty();
        String name = location.getStringOr("rotation", "");
        for (Rotation rotation : Rotation.values()) {
            if (rotation.name().toLowerCase(Locale.ROOT).equals(name))
                return Optional.of(new Site(road, kind, BlockPos.of(packed.get()), rotation));
        }
        return Optional.empty();
    }

    static boolean matchesCertificate(CompoundTag row, ServerLevel world, List<Site> sites) {
        return world.dimension().identifier().toString().equals(row.getStringOr("dimension", ""))
                && sites.stream().allMatch(site -> recordedSite(row, site.road(), site.kind()).filter(site::equals).isPresent());
    }
}
