package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;

/** Checks the exact certified location of a previously visited document. Never loads or creates a chunk. */
final class FerryArchive {
    private static final int MAX_PENDING_PER_SERVER = 8;
    private static final Map<MinecraftServer, Set<UUID>> PENDING = new WeakHashMap<>();

    record Claim(ServerLevel source, FerrySites.Site site, FerryEvidence evidence) {
        boolean loaded() { return evidence.loaded(source, site); }
        boolean missing() { return loaded() && !evidence.originalInWorld(source, site); }
    }

    private FerryArchive() {}

    static Optional<Claim> find(ServerLevel world, PlayerQuestData data, boolean allowUnloaded) {
        String road = FerryDiscovery.road(data);
        if (road.isEmpty() || !data.storyLanesWritable()) return Optional.empty();
        var certificate = FerrySites.certificate(world, road);
        var dimension = Identifier.tryParse(certificate.getStringOr("dimension", ""));
        if (dimension == null) return Optional.empty();
        var source = world.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (source == null) return Optional.empty();
        Claim unloaded = null;
        for (var evidence : FerryEvidence.required()) {
            if (evidence.known(data, road) || !FerryEvidence.visited(data, road, evidence.site)) continue;
            var site = FerrySites.recordedSite(certificate, road, evidence.site).orElse(null);
            if (site == null || evidence.position(site) == null) continue;
            var claim = new Claim(source, site, evidence);
            if (claim.missing()) return Optional.of(claim);
            if (allowUnloaded && unloaded == null && !claim.loaded()) unloaded = claim;
        }
        return Optional.ofNullable(unloaded);
    }

    static boolean request(ServerLevel world, ServerPlayer player, PlayerQuestData data) {
        var claim = find(world, data, true).orElse(null);
        if (claim == null) return false;
        var server = world.getServer();
        if (claim.missing()) return grant(server, player, data, claim);

        var actor = player.getUUID();
        var pending = PENDING.computeIfAbsent(server, ignored -> new HashSet<>());
        if (pending.size() >= MAX_PENDING_PER_SERVER || !pending.add(actor)) {
            player.sendSystemMessage(FerryDiscovery.text("answer.recovery_wait"));
            return true;
        }
        var pos = claim.evidence().position(claim.site());
        var chunkPos = new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
        int generation = data.progressGeneration();
        player.sendSystemMessage(FerryDiscovery.text("answer.recovery_wait"));
        claim.source().getChunkSource().chunkMap.read(chunkPos).whenCompleteAsync((saved, error) -> {
            pending.remove(actor);
            var reader = server.getPlayerList().getPlayer(actor);
            if (reader == null) return;
            var current = QuestState.get(server).getPlayerData(actor);
            if (current.progressGeneration() != generation || !stillEligible(current, claim)) return;
            boolean missing = claim.loaded() ? claim.missing()
                    : error == null && saved.filter(tag -> missingFromSavedChunk(claim, chunkPos, tag)).isPresent();
            if (missing && grant(server, reader, current, claim)) return;
            reader.sendSystemMessage(FerryDiscovery.text("answer.recovery_unconfirmed"));
        }, server);
        return true;
    }

    static boolean missingFromSavedChunk(Claim claim, ChunkPos expected, CompoundTag chunk) {
        // The raw chunk may predate 26.4's status-key rename even after the world is upgraded.
        var status = chunk.contains(SerializableChunkData.STATUS_TAG)
                ? SerializableChunkData.getChunkStatusFromTag(chunk)
                : chunk.read("Status", ChunkStatus.CODEC).orElse(ChunkStatus.EMPTY);
        if (chunk.getIntOr(SerializableChunkData.X_POS_TAG, Integer.MIN_VALUE) != expected.x()
                || chunk.getIntOr(SerializableChunkData.Z_POS_TAG, Integer.MIN_VALUE) != expected.z()
                || status != ChunkStatus.FULL) return false;
        var pos = claim.evidence().position(claim.site());
        var entries = chunk.getList("block_entities").orElse(null);
        if (entries == null) return false;
        for (var value : entries) {
            if (!(value instanceof CompoundTag entry) || entry.getIntOr("x", Integer.MIN_VALUE) != pos.getX()
                    || entry.getIntOr("y", Integer.MIN_VALUE) != pos.getY()
                    || entry.getIntOr("z", Integer.MIN_VALUE) != pos.getZ()) continue;
            if (claim.evidence().isLegacySign(claim.site())) {
                if (!"minecraft:sign".equals(entry.getStringOr("id", ""))) return true;
                var text = entry.get("front_text");
                return text == null || SignText.CODEC.parse(NbtOps.INSTANCE, text).result()
                        .map(sign -> !claim.evidence().hasLegacyText(sign)).orElse(false);
            }
            if (!"minecraft:lectern".equals(entry.getStringOr("id", ""))) return true;
            var book = entry.get("Book");
            if (book == null) return true;
            var ops = claim.source().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            return ItemStack.CODEC.parse(ops, book).result()
                    .map(stack -> !claim.evidence().hasOriginalBook(stack, claim.site())).orElse(false);
        }
        return true;
    }

    private static boolean stillEligible(PlayerQuestData data, Claim claim) {
        String road = claim.site().road();
        return data.storyLanesWritable() && road.equals(FerryDiscovery.road(data))
                && FerryEvidence.visited(data, road, claim.site().kind()) && !claim.evidence().known(data, road);
    }

    private static boolean grant(MinecraftServer server, ServerPlayer player, PlayerQuestData data, Claim claim) {
        if (!stillEligible(data, claim) || !claim.evidence().record(data, claim.site().road())) return false;
        QuestState.get(server).setDirty();
        player.sendSystemMessage(FerryDiscovery.text("answer.recover"));
        return true;
    }
}
