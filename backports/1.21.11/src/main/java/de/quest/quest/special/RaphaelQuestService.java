package de.quest.quest.special;

import de.quest.content.story.ShadowsTradeRoadEncounterService;
import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.network.FriendsQuestPayloads.Action;
import de.quest.network.FriendsQuestPayloads.Option;
import de.quest.network.FriendsQuestPayloads.Rewards;
import de.quest.network.FriendsQuestPayloads.View;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.registry.ModItems;
import de.quest.reward.RaphaelRecordDelivery;
import de.quest.village.VillageLifeState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Raphael shares the tavern conversation UI and owns a separate portable notebook session. */
public final class RaphaelQuestService {
    private static final String TEXT = "quest.village-quest.raphael.";
    public static final String TRACKER = "special:friend:raphael";
    private static final String PAID = "raphael.melody";
    private static final Map<UUID, Notebook> NOTEBOOKS = new HashMap<>();
    private static final int ALL = 7;
    private static final int SAMPLE_TICKS = 10;
    private static final int DWELL_SAMPLES = 3 * 20 / SAMPLE_TICKS;
    private static final Map<UUID, Listening> LISTENING = new HashMap<>();

    private record Listening(ServerLevel world, int water, int stone) {}

    enum Fragment {
        RHYTHM, MELODY, ECHO;
        int bit() { return 1 << ordinal(); }
        String key() { return name().toLowerCase(Locale.ROOT); }
        String replay() { return "replay_" + key(); }
    }

    record Progress(PlayerQuestData data) {
        int state() { return data.getTradeRouteInt("raphael.state"); }
        int fragments() { return data.getTradeRouteInt("raphael.fragments") & ALL; }
        boolean earned() { return PersonalResetReceipts.has(data, PAID); }
        boolean active() { return state() == 1 && !earned(); }
        boolean ready() { return active() && fragments() == ALL; }
        boolean heard(Fragment fragment) { return earned() || (fragments() & fragment.bit()) != 0; }
        boolean canReplayTune() { return earned() || ready(); }
        boolean accept() {
            if (state() != 0) return false;
            data.setTradeRouteInt("raphael.state", 1);
            return true;
        }
        boolean record(Fragment fragment) {
            if (!active() || (fragments() & fragment.bit()) != 0) return false;
            data.setTradeRouteInt("raphael.fragments", fragments() | fragment.bit());
            return true;
        }
        boolean abandon() {
            if (!active()) return false;
            data.setTradeRouteInt("raphael.state", 0);
            data.setTradeRouteInt("raphael.fragments", 0);
            data.setTradeRouteInt("raphael.sequence", 0);
            return true;
        }
        boolean finish() {
            if (!ready()) return false;
            data.setTradeRouteInt("raphael.state", 2);
            PersonalResetReceipts.record(data, PAID);
            return true;
        }
    }

    private static final class Notebook {
        final UUID id = UUID.randomUUID();
        final ServerLevel world;
        final int generation;
        final long expires;
        long revision;
        View last;

        Notebook(ServerLevel world, Progress progress) {
            this.world = world;
            generation = progress.data().progressGeneration();
            expires = world.getGameTime() + 6_000;
        }
    }

    private RaphaelQuestService() {}

    static Progress progress(ServerLevel world, UUID player) {
        return new Progress(QuestState.get(world.getServer()).getPlayerData(player));
    }

    public static boolean active(ServerLevel world, UUID player) { return progress(world, player).active(); }

    public static JournalActiveQuest journal(ServerLevel world, UUID player) {
        var progress = progress(world, player);
        boolean claimable=progress.earned() && RaphaelRecordDelivery.unclaimed(progress.data());
        if (!progress.active() && !claimable) return null;
        Component next=claimable?de.quest.reward.StoryRewardService.text("pending_short"):objective(progress);
        var lines=new ArrayList<>(details(progress));
        lines.add(SpecialQuestService.guestGiver(3));
        lines.add(Component.translatable("screen.village-quest.questmaster.rewards"));
        lines.add(text("reward"));
        lines.add(de.quest.reward.StoryRewardService.itemPreview(new ItemStack(ModItems.RAPHAEL_MUSIC_DISC)));
        return new JournalActiveQuest(new TrackerEntry(TRACKER, "special", text("title"), next),
                lines, de.quest.network.Payloads.JournalActionPayload.ACTION_RAPHAEL_NOTEBOOK);
    }

    public static de.quest.network.JourneyPayload.Node journey(ServerLevel world, ServerPlayer player, JournalActiveQuest running, boolean nearby) {
        var progress = progress(world, player.getUUID());
        var path = de.quest.network.JourneyPayload.Path.VILLAGE;
        var status = de.quest.network.JourneyPayload.Status.UNKNOWN;
        if (running != null) {
            status = progress.earned() || progress.ready()
                    ? de.quest.network.JourneyPayload.Status.READY : de.quest.network.JourneyPayload.Status.ACTIVE;
            return new de.quest.network.JourneyPayload.Node(path, status, text("title"), running.entry().shortObjective(),
                    TRACKER, -1).identified(TRACKER);
        }
        if (progress.earned())
            return new de.quest.network.JourneyPayload.Node(path, de.quest.network.JourneyPayload.Status.COMPLETED,
                    text("title"), Component.empty()).identified(TRACKER).archived("special:raphael");
        boolean available = nearby && permitted(world, player);
        return new de.quest.network.JourneyPayload.Node(path, available ? de.quest.network.JourneyPayload.Status.AVAILABLE : status,
                available ? text("title") : de.quest.quest.JourneyView.text("unknown"),
                de.quest.quest.JourneyView.text("guest_contact", de.quest.caravan.NpcNames.guest(de.quest.caravan.NpcNames.GUESTS.get(3)))).identified(TRACKER);
    }

    private static Component objective(Progress progress) {
        if (!progress.active()) return text("completed");
        if (progress.fragments() != ALL) return text("listen_objective", Integer.bitCount(progress.fragments()));
        return text("finish_objective");
    }

    private static List<Component> details(Progress progress) {
        var lines = new ArrayList<Component>();
        lines.add(objective(progress));
        if (progress.active() && progress.fragments() != ALL) {
            for (var fragment : Fragment.values()) lines.add(text("fragment." + fragment.key() + ".hint",
                    text((progress.fragments() & fragment.bit()) == 0 ? "missing" : "recorded")));
        }
        for (var fragment : Fragment.values()) {
            if (progress.heard(fragment)) lines.add(text("fragment." + fragment.key() + ".cue"));
        }
        if (progress.canReplayTune()) lines.add(text("tune_cue"));
        return List.copyOf(lines);
    }

    static View view(ServerLevel world, ServerPlayer player, UUID session, long revision, boolean initial, boolean valid,
                     Component name, Component lore, boolean notebook) {
        var progress = progress(world, player.getUUID());
        var options = new ArrayList<Option>();
        if (!progress.active()) {
            if (!notebook && progress.state() == 0) options.add(option("accept"));
            if (progress.earned()) {
                options.add(option("claim"));
                options.add(option("replace"));
            }
        }
        if (notebook) {
            for (var fragment : Fragment.values()) {
                if (progress.heard(fragment)) options.add(option(fragment.replay()));
            }
            if (progress.canReplayTune()) options.add(option("replay_tune"));
        }
        return new View(session, revision, initial, valid, "ravel", 0, progress.active(), name, text("title"),
                lore == null ? text(notebook ? "notebook_intro" : "offer") : lore,
                progress.active() || progress.earned() ? details(progress) : List.of(text("offer")),
                text("reward"), List.of(), List.of(), options, new Rewards(0, 0, List.of(new ItemStack(ModItems.RAPHAEL_MUSIC_DISC)), false));
    }

    private static Option option(String action) { return new Option(action, text("action." + action), true); }

    public static void openNotebook(ServerLevel world, ServerPlayer player) {
        var progress = progress(world, player.getUUID());
        if (!permitted(world, player) || !progress.active() && !progress.earned() || !ServerPlayNetworking.canSend(player, View.ID)) return;
        var notebook = new Notebook(world, progress);
        NOTEBOOKS.put(player.getUUID(), notebook);
        send(player, notebook, true);
    }

    static void handleNotebook(ServerPlayer player, Action action) {
        var notebook = NOTEBOOKS.get(player.getUUID());
        if (notebook == null || !notebook.id.equals(action.session())) return;
        if (action.action().equals("close")) { NOTEBOOKS.remove(player.getUUID()); return; }
        var world = notebook.world;
        var progress = progress(world, player.getUUID());
        if (!permitted(world, player) || world.getGameTime() > notebook.expires
                || progress.data().progressGeneration() != notebook.generation || !progress.active() && !progress.earned()) {
            disconnected(player.getUUID());
            if (ServerPlayNetworking.canSend(player, View.ID))
                ServerPlayNetworking.send(player, view(world, player, notebook.id, ++notebook.revision,
                        false, false, text("notebook"), null, true));
            return;
        }
        var current = view(world, player, notebook.id, notebook.revision, false, true, text("notebook"), null, true);
        if (FriendsQuestUiService.matches(notebook.last, action, current)) act(world, player, action.action(), true);
        send(player, notebook, false);
    }

    private static void send(ServerPlayer player, Notebook notebook, boolean initial) {
        notebook.last = view(notebook.world, player, notebook.id, ++notebook.revision, initial, true,
                text("notebook"), null, true);
        ServerPlayNetworking.send(player, notebook.last);
    }

    static void disconnected(UUID player) {
        NOTEBOOKS.remove(player);
        LISTENING.remove(player);
        RaphaelMusic.disconnected(player);
    }

    static void stopped(MinecraftServer server) {
        NOTEBOOKS.values().removeIf(session -> session.world.getServer() == server);
        LISTENING.values().removeIf(listening -> listening.world().getServer() == server);
        RaphaelMusic.stopped(server);
    }

    public static void tickMusic(MinecraftServer server) {
        RaphaelMusic.tick(server);
        for (var player : server.getPlayerList().getPlayers()) {
            if (Math.floorMod(server.getTickCount() + player.getId(), SAMPLE_TICKS) == 0) sample(player);
        }
    }

    public static boolean abandon(ServerPlayer player) {
        var world = player.level();
        if (!permitted(world, player) || !progress(world, player.getUUID()).abandon()) return false;
        FriendsQuestUiService.disconnected(player.getUUID());
        QuestState.get(world.getServer()).setDirty();
        return true;
    }

    /** Called only after the current Raphael conversation has passed speaker and visit checks. */
    static boolean turnIn(ServerLevel world, ServerPlayer player) {
        if (!permitted(world, player) || !progress(world, player.getUUID()).finish()) return false;
        LISTENING.remove(player.getUUID());
        QuestState.get(world.getServer()).setDirty();
        de.quest.network.GameplayStatsEvent.send(player, "quest", "completed", "special_raphael");
        player.sendSystemMessage(text("finish_raphael"));
        RaphaelMusic.cue(world, player, RaphaelMusic.TUNE);
        deliver(world, player, false);
        de.quest.quest.QuestBookHelper.refreshQuestBook(world, player);
        return true;
    }

    static void act(ServerLevel world, ServerPlayer player, String action, boolean notebook) {
        if (!permitted(world, player)) return;
        var quests = QuestState.get(world.getServer());
        var progress = progress(world, player.getUUID());
        switch (action) {
            case "accept" -> {
                if (notebook || !progress.accept()) return;
                de.quest.network.GameplayStatsEvent.send(player, "quest", "started", "special_raphael");
                player.sendSystemMessage(text("accepted"));
                de.quest.quest.QuestTrackerService.enableForAcceptedQuest(world, player);
            }
            case "replay_rhythm", "replay_melody", "replay_echo" -> {
                var fragment = Fragment.valueOf(action.substring("replay_".length()).toUpperCase(Locale.ROOT));
                if (!notebook || !progress.heard(fragment)) return;
                replay(world, player, RaphaelMusic.notes(fragment), "fragment." + fragment.key() + ".cue");
                return;
            }
            case "replay_tune" -> {
                if (!notebook || !progress.canReplayTune()) return;
                replay(world, player, RaphaelMusic.TUNE, "tune_cue");
                return;
            }
            case "claim", "replace" -> {
                if (!progress.earned()) return;
                deliver(world, player, action.equals("replace"));
            }
            default -> { return; }
        }
        quests.setDirty();
        de.quest.quest.QuestBookHelper.refreshQuestBook(world, player);
    }

    private static void replay(ServerLevel world, ServerPlayer player, List<RaphaelMusic.Note> notes, String cue) {
        player.sendSystemMessage(text(RaphaelMusic.play(world, player, notes, false) ? cue : "playback_busy"));
    }

    private static void deliver(ServerLevel world, ServerPlayer player, boolean replace) {
        var result = RaphaelRecordDelivery.issue(world, player, replace);
        Component delivery=result==de.quest.reward.PersonalKeepsakeDelivery.Result.RECOVERY_REQUIRED
                ? Component.translatable("reward.village-quest.delivery_held")
                : text("delivery." + result.name().toLowerCase(Locale.ROOT));
        if (result==de.quest.reward.PersonalKeepsakeDelivery.Result.ISSUED
                || result==de.quest.reward.PersonalKeepsakeDelivery.Result.FULL) {
            boolean received=result==de.quest.reward.PersonalKeepsakeDelivery.Result.ISSUED;
            var record=new ItemStack(ModItems.RAPHAEL_MUSIC_DISC);
            var row=new de.quest.network.StoryRewardOverviewPayload.RewardRow(record,record.getHoverName(),delivery,received);
            de.quest.reward.StoryRewardService.present(player,text("title"),List.of(text("reward")),List.of(row),received);
        } else player.sendSystemMessage(delivery);
    }

    private static boolean permitted(ServerLevel world, ServerPlayer player) {
        return player.level() == world && player.isAlive() && !player.isSpectator()
                && !de.quest.shrine.VillageIntroRequestService.blocksActions(world, player.getUUID());
    }

    public static void heardBell(ServerLevel world, ServerPlayer player, BlockPos bell) {
        if (!permitted(world, player)) return;
        var progress = progress(world, player.getUUID());
        if (!progress.active() || progress.heard(Fragment.RHYTHM)) return;
        var village = ShadowsTradeRoadEncounterService.currentVillage(world, bell);
        if (village == null) return;
        var key = new VillageLifeState.VillageKey(world.dimension().identifier().toString(), village.centerX(), village.centerZ());
        if (VillageLifeState.get(world.getServer()).status(key) == VillageLifeState.Status.ACTIVE)
            collect(player, progress, Fragment.RHYTHM);
    }

    private static void sample(ServerPlayer player) {
        var world = player.level();
        var progress = progress(world, player.getUUID());
        if (!permitted(world, player) || !progress.active() || progress.ready()) {
            LISTENING.remove(player.getUUID());
            return;
        }
        var previous = LISTENING.get(player.getUUID());
        if (previous == null || previous.world() != world) previous = new Listening(world, 0, 0);
        var position = player.blockPosition();
        int water = !progress.heard(Fragment.MELODY) && nearFlowingWater(world, position) ? previous.water() + 1 : 0;
        int stone = !progress.heard(Fragment.ECHO) && insideStoneShelter(world, position) ? previous.stone() + 1 : 0;
        if (water >= DWELL_SAMPLES) collect(player, progress, Fragment.MELODY);
        else if (stone >= DWELL_SAMPLES) collect(player, progress, Fragment.ECHO);
        LISTENING.put(player.getUUID(), new Listening(world,
                Math.min(water, DWELL_SAMPLES), Math.min(stone, DWELL_SAMPLES)));
    }

    private static boolean collect(ServerPlayer player, Progress progress, Fragment fragment) {
        if (!progress.record(fragment)) return false;
        var world = player.level();
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(text("fragment." + fragment.key() + ".found"));
        RaphaelMusic.cue(world, player, RaphaelMusic.notes(fragment));
        de.quest.quest.QuestBookHelper.refreshQuestBook(world, player);
        return true;
    }

    static boolean nearFlowingWater(ServerLevel world, BlockPos position) {
        for (var nearby : BlockPos.betweenClosed(position.offset(-2, -1, -2), position.offset(2, 1, 2))) {
            if (nearby.distSqr(position) > 5 || !world.hasChunkAt(nearby)) continue;
            var fluid = world.getFluidState(nearby);
            if (fluid.is(FluidTags.WATER) && !fluid.isSource()) return true;
        }
        return false;
    }

    static boolean insideStoneShelter(ServerLevel world, BlockPos position) {
        if (!world.hasChunkAt(position) || !world.isInValidBounds(position.below())
                || world.canSeeSky(position) || !world.getBlockState(position.below()).isFaceSturdy(world, position.below(), Direction.UP))
            return false;
        int stoneSurfaces = stone(world.getBlockState(position.below())) ? 1 : 0;
        for (int height = 2; height <= 16 && world.isInValidBounds(position.above(height)); height++) {
            var overhead = world.getBlockState(position.above(height));
            if (overhead.isAir()) continue;
            if (stone(overhead)) stoneSurfaces++;
            break;
        }
        for (var direction : Direction.Plane.HORIZONTAL) {
            for (int distance = 1; distance <= 4; distance++) {
                var nearby = position.relative(direction, distance);
                if (!world.hasChunkAt(nearby)) break;
                var surface = world.getBlockState(nearby);
                if (stone(surface)) stoneSurfaces++;
                if (!surface.isAir()) break;
            }
        }
        return stoneSurfaces >= 2;
    }

    private static boolean stone(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(Blocks.COBBLESTONE) || state.is(Blocks.COBBLED_DEEPSLATE)
                || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.TUFF);
    }

    private static Component text(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
