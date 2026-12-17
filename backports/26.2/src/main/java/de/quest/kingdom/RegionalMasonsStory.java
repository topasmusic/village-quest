package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.guildtown.GuildTownProgress;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.village.GuildCornerLandmarkState;
import de.quest.village.GuildCornerLandmarkState.LandmarkSnapshot;
import de.quest.village.VillageLifeState;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** A regional oral tradition resolved by examining the masonry on a generated guild shelter. */
public final class RegionalMasonsStory {
    private static final String KEY = "kingdoms.regional_masons.v1";
    private static final String TEXT = "message.village-quest.regional_masons.";
    public static final String STONE_CHRONICLE = "guild_masons.stone";
    public static final String SAND_CHRONICLE = "guild_masons.sand";
    enum Stage { OPEN, STONE, SAND, HEARD }
    record Case(UUID origin, UUID target, int revision, Stage stage) {
        Case stage(Stage next) { return new Case(origin, target, revision, next); }
    }
    record Talk(Component line, Case next) {}

    private RegionalMasonsStory() {}

    static boolean canAbandon(PlayerQuestData data) {
        var story = read(data);
        return story != null && story.stage() == Stage.OPEN;
    }

    static void abandon(PlayerQuestData data) { data.setTradeRouteString(KEY,""); }

    static Case read(PlayerQuestData data) {
        String saved = data.getTradeRouteString(KEY);
        if (saved.length() > 112) return null;
        var row = saved.split("/", -1);
        if (row.length != 4) return null;
        try {
            var origin = UUID.fromString(row[0]);
            var target = UUID.fromString(row[1]);
            int revision = Integer.parseInt(row[2]);
            return revision < 0 || origin.equals(target) ? null : new Case(origin, target, revision, Stage.valueOf(row[3]));
        } catch (IllegalArgumentException invalid) { return null; }
    }

    static void save(PlayerQuestData data, Case value) {
        data.setTradeRouteString(KEY, value.origin + "/" + value.target + "/" + value.revision + "/" + value.stage);
    }

    static Talk talk(ServerLevel world, ServerPlayer actor, LivingKingdomsState state,
                     PlayerQuestData data, KingdomPersonRegistry.View person) {
        if (state.readOnly() || person.role() != KingdomPersonRegistry.Role.LEADER) return null;
        var story = read(data);
        if (story == null) {
            return data.getTradeRouteString(KEY).isEmpty() ? offer(world, actor, state, data, person.village()) : null;
        }
        if (!person.village().equals(story.origin)) return null;
        return switch (story.stage) {
            case OPEN -> {
                var site = currentSite(world, state, story);
                if (site != null) yield new Talk(hint(state, story, site), null);
                var replacement = offer(world, actor, state, data, story.origin);
                yield replacement == null ? new Talk(t("paused"), null) : replacement;
            }
            case STONE -> new Talk(t("ending_stone"), story.stage(Stage.HEARD));
            case SAND -> new Talk(t("ending_sand"), story.stage(Stage.HEARD));
            case HEARD -> null;
        };
    }

    private static Talk offer(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, PlayerQuestData data, UUID origin) {
        if (data.getTradeRouteInt("route_count") <= 0) return null;
        for (var route : KingdomRouteConnections.read(state, VillageLifeState.get(world.getServer()), actor.getUUID(), data)) {
            if (!route.active() || !(route.home().equals(origin) || route.destination().equals(origin))) continue;
            UUID target = route.home().equals(origin) ? route.destination() : route.home();
            var site = site(world, state, target);
            if (site == null || !intactWhenLoaded(world, site)) continue;
            var story = new Case(origin, target, site.revision(), Stage.OPEN);
            return new Talk(hint(state, story, site), story);
        }
        return null;
    }

    private static Component hint(LivingKingdomsState state, Case story, LandmarkSnapshot site) {
        var pos = site.cornerPos();
        return t("hint", state.village(story.target).orElseThrow().name(), pos.getX(), pos.getY(), pos.getZ());
    }

    private static LandmarkSnapshot site(ServerLevel world, LivingKingdomsState state, UUID village) {
        var town = state.village(village).orElse(null);
        if (state.readOnly() || town == null || town.origin() != LivingKingdomsState.Origin.GENERATED) return null;
        var legacy = town.legacyKey();
        var landmarks = GuildCornerLandmarkState.get(world.getServer());
        var site = landmarks.snapshot(new GuildCornerLandmarkState.VillageKey(legacy.dimension(), legacy.anchorX(), legacy.anchorZ())).orElse(null);
        return site != null && landmarks.isCurrentGeneratedPost(site) ? site : null;
    }

    private static LandmarkSnapshot currentSite(ServerLevel world, LivingKingdomsState state, Case story) {
        var site = site(world, state, story.target);
        return site != null && site.revision() == story.revision && intactWhenLoaded(world, site) ? site : null;
    }

    static List<BlockPos> pillars(LandmarkSnapshot site) {
        var facing = Direction.valueOf(site.facing().name());
        return List.of(site.cornerPos().relative(facing.getClockWise(), 2), site.cornerPos().relative(facing.getCounterClockWise(), 2));
    }

    private static Block material(LandmarkSnapshot site) {
        return site.style() == GuildCornerLandmarkState.CornerStyle.DESERT ? Blocks.CHISELED_SANDSTONE : Blocks.STONE_BRICKS;
    }

    private static boolean intactWhenLoaded(ServerLevel world, LandmarkSnapshot site) {
        if (world.hasChunkAt(site.cornerPos()) && !(world.getBlockState(site.cornerPos()).getBlock()
                instanceof de.quest.content.block.GuildNoticePostBlock))
            return false;
        return pillars(site).stream().anyMatch(pos -> !world.hasChunkAt(pos) || world.getBlockState(pos).is(material(site)));
    }

    public static void inspect(ServerLevel world, ServerPlayer actor, BlockHitResult hit) {
        if (world != actor.level() || world != world.getServer().overworld() || !world.getServer().isSameThread()
                || !actor.isAlive() || actor.isRemoved() || actor.isSpectator() || !actor.isShiftKeyDown()
                || !actor.getMainHandItem().isEmpty()) return;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayersView().get(actor.getUUID());
        var story = data == null ? null : read(data);
        if (story == null || story.stage != Stage.OPEN) return;
        var state = LivingKingdomsState.get(world.getServer());
        var site = currentSite(world, state, story);
        var pos = hit.getBlockPos();
        if (site == null || !pillars(site).contains(pos) || !world.hasChunkAt(pos)
                || !world.hasChunkAt(site.cornerPos()) || !world.getBlockState(pos).is(material(site))) return;
        var ray = world.clip(new ClipContext(actor.getEyePosition(), actor.getEyePosition().add(actor.getLookAngle().scale(5)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, actor));
        if (ray.getType() != HitResult.Type.BLOCK || !ray.getBlockPos().equals(pos)) return;
        boolean sand = material(site) == Blocks.CHISELED_SANDSTONE;
        var identity = new GuildTownProgress.VillageIdentity(actor.getUUID(), site.key().anchorX(), site.key().anchorZ());
        GuildTownProgress.addPersonalChronicle(data, identity, sand ? SAND_CHRONICLE : STONE_CHRONICLE, true, world.getGameTime());
        save(data, story.stage(sand ? Stage.SAND : Stage.STONE));
        quests.setDirty();
        actor.sendSystemMessage(t(sand ? "found_sand" : "found_stone"));
    }

    public static List<JournalActiveQuest> journal(ServerLevel world, ServerPlayer actor) {
        var story = read(QuestState.get(world.getServer()).getPlayerData(actor.getUUID()));
        if (story == null || story.stage == Stage.HEARD) return List.of();
        var state = LivingKingdomsState.get(world.getServer());
        var site = story.stage == Stage.OPEN ? currentSite(world, state, story) : null;
        var origin = state.anchors().official(story.origin, BuildingScanner.Role.COUNCIL).orElse(null);
        boolean returning = story.stage != Stage.OPEN;
        var goal = returning ? origin == null || state.anchors().knownDetached(story.origin, BuildingScanner.Role.COUNCIL)
                ? t("paused_return") : t("return") : site == null ? t("paused") : t("short");
        var details = returning && origin != null ? RegionalRoadStory.t("location", origin.position().getX(),
                origin.position().getY(), origin.position().getZ()) : site == null ? goal : hint(state, story, site);
        return List.of(new JournalActiveQuest(new TrackerEntry("special:regional_masons", "special", t("title"), goal),
                List.of(details), -1));
    }

    static Component t(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
