package de.quest.kingdom;

import de.quest.content.block.GuildNoticePostBlock;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.village.GuildCornerLandmarkState;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** A local oral history, checked by reading the public face of a real Guild Corner notice post. */
public final class NoticePostStory {
    private static final String KEY = "kingdoms.notice_post_story.v1";
    private static final String TEXT = "message.village-quest.notice_post_story.";
    record Case(UUID village, Direction observed, boolean complete, boolean recalled) {}
    record Talk(Component line, Case next) {}

    private NoticePostStory() {}

    static boolean canAbandon(PlayerQuestData data) {
        var story = read(data);
        return story != null && !story.complete();
    }

    static void abandon(PlayerQuestData data) { data.setTradeRouteString(KEY,""); }

    static Case read(PlayerQuestData data) {
        String raw = data.getTradeRouteString(KEY);
        if (raw.length() > 64) return null;
        String[] fields = raw.split("/", -1);
        if (fields.length != 2) return null;
        try {
            var village = UUID.fromString(fields[0]);
            return switch (fields[1]) {
                case "open" -> new Case(village, null, false, false);
                case "done" -> new Case(village, null, true, false);
                case "recalled" -> new Case(village, null, true, true);
                default -> {
                    var facing = Direction.valueOf(fields[1]);
                    yield facing.getAxis().isHorizontal() ? new Case(village, facing, false, false) : null;
                }
            };
        } catch (IllegalArgumentException invalid) { return null; }
    }

    static void save(PlayerQuestData data, Case story) {
        String stage = story.recalled ? "recalled" : story.complete ? "done" : story.observed == null ? "open" : story.observed.name();
        data.setTradeRouteString(KEY, story.village + "/" + stage);
    }

    static Talk talk(ServerLevel world, LivingKingdomsState state, PlayerQuestData data, KingdomPersonRegistry.View person) {
        if (state.readOnly() || person.role() != KingdomPersonRegistry.Role.INNKEEPER) return null;
        var village = person.village();
        var story = read(data);
        if (story != null && !village.equals(story.village)) {
            var previous = site(world, state, story.village);
            if (story.complete || story.observed != null || previous != null
                    && (!world.hasChunkAt(previous.cornerPos()) || physical(world, previous) != null)) return null;
            story = null;
        } else if (story == null && !data.getTradeRouteString(KEY).isEmpty()) return null;
        if (story != null && story.complete)
            return story.recalled ? null : new Talk(t("recalled"), new Case(village, null, true, true));
        var site = site(world, state, village);
        if (site == null || world.hasChunkAt(site.cornerPos()) && physical(world, site) == null) {
            if (story == null) return null;
            if (story.observed != null)
                return new Talk(t("ending_lost", direction(story.observed)), new Case(village, null, true, false));
            return new Talk(t("paused_site"), null);
        }
        var pos = site.cornerPos();
        if (story != null && story.observed != null) {
            if (story.observed == facing(site)) return new Talk(t("ending", direction(story.observed)), new Case(village, null, true, false));
            return new Talk(t("changed", pos.getX(), pos.getY(), pos.getZ()), new Case(village, null, false, false));
        }
        if (story == null && !world.hasChunkAt(pos)) return null;
        return new Talk(t(story == null ? "offer" : "clue", pos.getX(), pos.getY(), pos.getZ()),
                story == null ? new Case(village, null, false, false) : null);
    }

    public static void readBoard(ServerLevel world, ServerPlayer actor, BlockPos pos) {
        if (world != world.getServer().overworld() || !world.getServer().isSameThread()
                || !actor.isAlive() || actor.isSpectator() || actor.isRemoved()) return;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        var story = read(data);
        if (story == null || story.complete) return;
        var site = site(world, LivingKingdomsState.get(world.getServer()), story.village);
        if (site == null || !site.cornerPos().equals(pos)) return;
        var facing = physical(world, site);
        if (facing == null || facing == story.observed || !atFront(pos, facing, actor.getX(), actor.getZ())) return;
        var hit = world.clip(new net.minecraft.world.level.ClipContext(actor.getEyePosition(),
                actor.getEyePosition().add(actor.getLookAngle().scale(6)), net.minecraft.world.level.ClipContext.Block.OUTLINE,
                net.minecraft.world.level.ClipContext.Fluid.NONE, actor));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || !pos.equals(hit.getBlockPos())) return;
        actor.sendSystemMessage(t("observed", direction(facing)));
        save(data, new Case(story.village, facing, false, false));
        quests.setDirty();
    }

    static boolean atFront(BlockPos pos, Direction direction, double x, double z) {
        return (x - pos.getX() - 0.5) * direction.getStepX() + (z - pos.getZ() - 0.5) * direction.getStepZ() > 0.5;
    }

    public static List<JournalActiveQuest> journal(ServerLevel world, ServerPlayer actor) {
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var story = read(data);
        if (story == null || story.complete) return List.of();
        var state = LivingKingdomsState.get(world.getServer());
        var site = site(world, state, story.village);
        var inn = state.anchors().official(story.village, BuildingScanner.Role.INN).orElse(null);
        if (inn == null || state.anchors().knownDetached(story.village, BuildingScanner.Role.INN))
            return journalEntry(t("paused_inn"), null);
        if (site == null || world.hasChunkAt(site.cornerPos()) && physical(world, site) == null)
            return story.observed == null ? journalEntry(t("paused_site"), null) : journalEntry(t("return"), inn.position());
        boolean returnToInn = story.observed == facing(site);
        return journalEntry(t(returnToInn ? "return" : "objective"), returnToInn ? inn.position() : site.cornerPos());
    }

    private static List<JournalActiveQuest> journalEntry(Component objective, BlockPos pos) {
        return List.of(new JournalActiveQuest(new TrackerEntry("special:notice_post_story", "special", t("title"), objective),
                pos == null ? List.of(objective) : List.of(objective, RegionalRoadStory.t("location", pos.getX(), pos.getY(), pos.getZ())), -1));
    }

    private static GuildCornerLandmarkState.LandmarkSnapshot site(ServerLevel world, LivingKingdomsState state, UUID village) {
        var town = state.village(village).orElse(null);
        if (state.readOnly() || town == null || town.origin() != LivingKingdomsState.Origin.GENERATED) return null;
        var key = town.legacyKey();
        var landmarks = GuildCornerLandmarkState.get(world.getServer());
        var site = landmarks.snapshot(new GuildCornerLandmarkState.VillageKey(key.dimension(), key.anchorX(), key.anchorZ())).orElse(null);
        return site != null && landmarks.isCurrentGeneratedPost(site) ? site : null;
    }

    private static Direction physical(ServerLevel world, GuildCornerLandmarkState.LandmarkSnapshot site) {
        if (!world.hasChunkAt(site.cornerPos())) return null;
        var state = world.getBlockState(site.cornerPos());
        var facing = facing(site);
        return state.getBlock() instanceof GuildNoticePostBlock && state.getValue(GuildNoticePostBlock.FACING) == facing ? facing : null;
    }

    private static Direction facing(GuildCornerLandmarkState.LandmarkSnapshot site) { return Direction.valueOf(site.facing().name()); }
    private static Component direction(Direction direction) { return t("facing." + direction.name().toLowerCase(Locale.ROOT)); }
    static Component t(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
