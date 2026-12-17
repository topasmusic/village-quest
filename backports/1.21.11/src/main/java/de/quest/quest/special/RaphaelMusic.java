package de.quest.quest.special;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Short notebook motifs played with vanilla instruments to the listener alone. */
final class RaphaelMusic {
    record Note(Holder<SoundEvent> instrument, int semitone, float volume, int beats) {}

    private static final List<Note> RHYTHM = List.of(
            new Note(SoundEvents.NOTE_BLOCK_BELL, -5, .55f, 4),
            new Note(SoundEvents.NOTE_BLOCK_BELL, -5, .45f, 4),
            new Note(SoundEvents.NOTE_BLOCK_BELL, 0, .55f, 12));
    private static final List<Note> MELODY = List.of(
            new Note(SoundEvents.NOTE_BLOCK_HARP, 0, .65f, 5),
            new Note(SoundEvents.NOTE_BLOCK_HARP, 2, .65f, 5),
            new Note(SoundEvents.NOTE_BLOCK_HARP, 7, .65f, 5),
            new Note(SoundEvents.NOTE_BLOCK_HARP, 4, .65f, 10));
    private static final List<Note> ECHO = List.of(
            new Note(SoundEvents.NOTE_BLOCK_CHIME, 4, .65f, 6),
            new Note(SoundEvents.NOTE_BLOCK_CHIME, 4, .4f, 6),
            new Note(SoundEvents.NOTE_BLOCK_CHIME, 4, .22f, 10));
    static final List<Note> TUNE = Stream.of(RHYTHM, MELODY, ECHO).flatMap(List::stream).toList();

    private record Playback(ServerLevel world, List<Note> notes, int index, long at) {}
    private static final Map<UUID, Playback> PLAYING = new HashMap<>();

    private RaphaelMusic() {}

    static List<Note> notes(RaphaelQuestService.Fragment fragment) {
        return switch (fragment) {
            case RHYTHM -> RHYTHM;
            case MELODY -> MELODY;
            case ECHO -> ECHO;
        };
    }

    static boolean play(ServerLevel world, ServerPlayer player, List<Note> notes, boolean interrupt) {
        if (!interrupt && PLAYING.containsKey(player.getUUID())) return false;
        PLAYING.put(player.getUUID(), new Playback(world, notes, 0, world.getGameTime()));
        return true;
    }

    static void cue(ServerLevel world, ServerPlayer player, List<Note> notes) {
        var current = PLAYING.get(player.getUUID());
        if (current == null || current.world() != world) {
            play(world, player, notes, true);
            return;
        }
        var pending = Stream.concat(current.notes().stream().skip(current.index()), notes.stream()).toList();
        PLAYING.put(player.getUUID(), new Playback(world, pending, 0, current.at()));
    }

    static void tick(MinecraftServer server) {
        var iterator = PLAYING.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var playback = entry.getValue();
            if (playback.world().getServer() != server) continue;
            long now = playback.world().getGameTime();
            if (now < playback.at()) continue;
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.level() != playback.world() || !player.isAlive()
                    || playback.index() == playback.notes().size()) {
                iterator.remove();
                continue;
            }
            var note = playback.notes().get(playback.index());
            float pitch = (float) Math.pow(2, note.semitone() / 12.0);
            player.connection.send(new ClientboundSoundPacket(note.instrument(), SoundSource.RECORDS,
                    player.getX(), player.getY(), player.getZ(), note.volume(), pitch, player.getRandom().nextLong()));
            entry.setValue(new Playback(playback.world(), playback.notes(), playback.index() + 1, now + note.beats()));
        }
    }

    static void disconnected(UUID player) { PLAYING.remove(player); }

    static void stopped(MinecraftServer server) {
        PLAYING.values().removeIf(playback -> playback.world().getServer() == server);
    }
}
