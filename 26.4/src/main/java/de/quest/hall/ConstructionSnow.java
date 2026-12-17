package de.quest.hall;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

/** Vanilla snow layers have no provenance. Remember successful player placements at block resolution. */
public final class ConstructionSnow {
    private static AttachmentType<CompoundTag> placements;

    private ConstructionSnow() {}

    static void install() {
        placements = AttachmentRegistry.create(Identifier.parse("village-quest:placed_snow"),
                builder -> builder.persistent(CompoundTag.CODEC));
    }

    public static void recordPlacement(ServerLevel world, BlockPos pos) {
        if (placements == null || !world.getBlockState(pos).is(Blocks.SNOW)) return;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4);
        if (chunk != null) remember(chunk,pos,true);
    }

    public static void removePlacement(LevelChunk chunk, BlockPos pos) {
        if (placements != null) remember(chunk,pos,false);
    }

    static boolean placedByPlayer(ServerLevel world, BlockPos pos) {
        if (placements == null) return false;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4);
        if (chunk == null) return false;
        return contains(((AttachmentTarget) chunk).getAttached(placements),pos);
    }

    private static void remember(LevelChunk chunk, BlockPos pos, boolean placed) {
        var target = (AttachmentTarget) chunk;
        var previous = target.getAttached(placements);
        if (contains(previous,pos) == placed) return;
        var updated = previous == null ? new CompoundTag() : previous.copy();
        String key = Long.toString(pos.asLong());
        if (placed) updated.putBoolean(key,true);
        else updated.remove(key);
        target.setAttached(placements,updated.isEmpty() ? null : updated);
        chunk.markUnsaved();
    }

    static boolean contains(CompoundTag values, BlockPos pos) {
        return values != null && values.getBooleanOr(Long.toString(pos.asLong()),false);
    }
}
