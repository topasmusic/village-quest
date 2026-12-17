package de.quest.hall;

import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** The marker is written in the same chunk as the physical crate. */
public final class HallCrateMarkers {
    private static AttachmentType<CompoundTag> crates;
    private HallCrateMarkers() {}

    static void install() {
        crates=AttachmentRegistry.create(Identifier.parse("village-quest:hall_crates"),
                builder -> builder.persistent(CompoundTag.CODEC));
    }

    static boolean owns(ServerLevel world,BlockPos at,UUID project,boolean repair) {
        return (project+(repair?":repair":":build")).equals(identity(world,at));
    }

    static String identity(ServerLevel world,BlockPos at) {
        var chunk=world.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
        if (chunk==null || crates==null) return "";
        var doc=((AttachmentTarget)chunk).getAttached(crates);
        return doc==null?"":doc.getStringOr(Long.toString(at.asLong()),"");
    }

    static void claim(ServerLevel world,BlockPos at,UUID project,boolean repair) {
        var chunk=world.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
        if (chunk!=null) write(chunk,at,project+(repair?":repair":":build"));
    }

    public static void clear(LevelChunk chunk,BlockPos at) {
        if (crates!=null) write(chunk,at,null);
    }

    private static void write(LevelChunk chunk,BlockPos at,String value) {
        var target=(AttachmentTarget)chunk;
        var stored=target.getAttached(crates);
        String key=Long.toString(at.asLong());
        if (value==null && (stored==null || !stored.contains(key))) return;
        var updated=stored==null?new CompoundTag():stored.copy();
        if (value==null) updated.remove(key); else updated.putString(key,value);
        target.setAttached(crates,updated.isEmpty()?null:updated);
        chunk.markUnsaved();
    }
}
