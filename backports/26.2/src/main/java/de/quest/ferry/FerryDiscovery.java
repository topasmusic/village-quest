package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.ferry.FerrySites.Site;
import de.quest.network.FerryReadingPayload;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class FerryDiscovery {
    public static final String ROAD = "ferry.v1.followed";
    private static final String ALTERNATIVE_ROAD = "ferry.v1.alternative";
    public record Rumour(String road, Component direction, int distance) {}

    private FerryDiscovery() {}

    public static void installHints() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 10 != 0) return;
            for (var player : server.getPlayerList().getPlayers()) {
                if (!player.isAlive() || player.isSpectator() || !Level.OVERWORLD.equals(player.level().dimension())
                        || !ServerPlayNetworking.canSend(player, FerryReadingPayload.Hint.ID)) continue;
                var world = player.level();
                var trace = trace(world, player, reach(player));
                if (trace.getType() != HitResult.Type.BLOCK) continue;
                var pos = trace.getBlockPos();
                if (!world.hasChunkAt(pos)) continue;
                boolean carved = world.getBlockState(pos).is(Blocks.CHISELED_TUFF)
                        || world.getBlockState(pos).is(Blocks.CHISELED_POLISHED_BLACKSTONE);
                boolean marked = world.getBlockEntity(pos) instanceof LecternBlockEntity lectern
                        && FerryEvidence.isReading(FerryEvidence.marker(lectern));
                if (!marked && !carved) continue;
                var site = FerryTrial.siteAt(world, pos).orElse(null);
                if (site == null || FerrySites.revision(site.road()) != 2) continue;
                var evidence = (marked ? FerryEvidence.at(site, pos).filter(entry -> entry.present(world, site))
                        : FerrySites.missingAtAlternate(world, site, pos)).orElse(null);
                if (evidence != null) ServerPlayNetworking.send(player, new FerryReadingPayload.Hint(
                        world.dimension().identifier(), pos, evidence.key, carved));
            }
        });
    }

    public static String road(PlayerQuestData data) { return data.getTradeRouteString(ROAD); }
    public static Component text(String key,Object... args) { return Component.translatable("quest.village-quest.ferry."+key,args); }

    public static Optional<Rumour> rumour(ServerLevel world, BlockPos from, String exclude) {
        return FerryTrial.nearbyRoad(world, from, exclude).map(site -> {
            int dx = site.origin().getX() - from.getX();
            int dz = site.origin().getZ() - from.getZ();
            String direction = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? "east" : "west") : (dz > 0 ? "south" : "north");
            int blocks = (int) Math.round(Math.hypot(dx, dz) / 25) * 25;
            return new Rumour(site.road(), text("direction." + direction), blocks);
        });
    }

    private static boolean canChangeRoad(PlayerQuestData data) {
        return data.storyLanesWritable() && !road(data).isEmpty() && FerryStory.decision(data).isEmpty()
                && !data.hasStoryCompleted(de.quest.quest.story.StoryArcType.FERRY_ROAD.id());
    }

    public static String alternateRoad(ServerLevel world, PlayerQuestData data) {
        String alternate = data.getTradeRouteString(ALTERNATIVE_ROAD);
        if (!canChangeRoad(data) || alternate.isEmpty() || alternate.equals(road(data))
                || !FerryEvidence.visitedRoad(data, alternate)) return "";
        var certificate = FerrySites.certificate(world, alternate);
        if (!Level.OVERWORLD.identifier().toString().equals(certificate.getStringOr("dimension", ""))
                || FerrySites.KINDS.stream().anyMatch(kind -> FerrySites.recordedSite(certificate, alternate, kind).isEmpty()))
            return "";
        return alternate;
    }

    public static boolean changeRoad(ServerLevel world, PlayerQuestData data, String requested) {
        if (requested.isEmpty() || !requested.equals(alternateRoad(world, data))) return false;
        String earlier = road(data);
        data.setTradeRouteString(ROAD, requested);
        data.setTradeRouteString(ALTERNATIVE_ROAD, earlier);
        return true;
    }


    public static InteractionResult examine(ServerLevel world, ServerPlayer player, BlockHitResult hit) {
        if (player.isSpectator() || !player.isAlive() || player.level() != world
                || !world.getServer().isSameThread() || hit.getType() != HitResult.Type.BLOCK) return InteractionResult.PASS;
        BlockPos pos = hit.getBlockPos();
        double reach = reach(player);
        if (!world.hasChunkAt(pos) || player.getEyePosition().distanceToSqr(hit.getLocation()) > reach * reach)
            return InteractionResult.PASS;
        var blockEntity = world.getBlockEntity(pos);
        boolean writtenClue = blockEntity instanceof LecternBlockEntity || blockEntity instanceof SignBlockEntity;
        boolean alternate = FerrySites.possibleAlternate(world.getBlockState(pos));
        if (!writtenClue && !alternate) return InteractionResult.PASS;
        var trace = trace(world, player, reach);
        if (trace.getType() != HitResult.Type.BLOCK || !trace.getBlockPos().equals(pos)) return InteractionResult.PASS;

        Optional<Site> site = FerryTrial.siteAt(world, pos);
        if (site.isEmpty()) site = FerrySites.naturalAt(world, pos);
        if (site.isEmpty()) return InteractionResult.PASS;
        return inspect(world, player, site.get(), pos);
    }

    private static double reach(ServerPlayer player) { return Math.min(5, player.blockInteractionRange()); }

    static BlockHitResult trace(ServerLevel world, ServerPlayer player, double distance) {
        var eye = player.getEyePosition();
        var end = eye.add(player.getLookAngle().scale(distance));
        var from = BlockPos.containing(eye);
        var to = BlockPos.containing(end);
        var chunks = world.getChunkSource();
        for (int x = Math.min(from.getX(), to.getX()) >> 4; x <= Math.max(from.getX(), to.getX()) >> 4; x++)
            for (int z = Math.min(from.getZ(), to.getZ()) >> 4; z <= Math.max(from.getZ(), to.getZ()) >> 4; z++)
                if (chunks.getChunkNow(x, z) == null) return BlockHitResult.miss(end, Direction.UP, to);
        return world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
    }

    static InteractionResult inspect(ServerLevel world, ServerPlayer player, Site site, BlockPos pos) {
        var original = FerryEvidence.at(site, pos).filter(evidence -> evidence.present(world, site));
        if (original.isPresent()) return read(world, player, site, original.get());
        return FerrySites.missingAtAlternate(world, site, pos)
                .map(evidence -> read(world, player, site, evidence)).orElse(InteractionResult.PASS);
    }

    private static InteractionResult read(ServerLevel world, ServerPlayer player, Site site, FerryEvidence evidence) {
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(player.getUUID());
        boolean newEvidence = evidence.record(data, site.road());
        boolean newAlternative = canChangeRoad(data) && !road(data).equals(site.road())
                && !data.getTradeRouteString(ALTERNATIVE_ROAD).equals(site.road());
        if (newAlternative) {
            data.setTradeRouteString(ALTERNATIVE_ROAD, site.road());
            player.sendSystemMessage(text("switch_hint"));
        }
        if (newEvidence || newAlternative) quests.setDirty();
        if (ServerPlayNetworking.canSend(player, FerryReadingPayload.ID)) {
            ServerPlayNetworking.send(player, new FerryReadingPayload(evidence.key));
        } else {
            player.sendSystemMessage(text("reading." + evidence.key + ".body"));
        }
        return InteractionResult.SUCCESS;
    }

    public static boolean canRecover(ServerLevel world, PlayerQuestData data) {
        return FerryArchive.find(world, data, true).isPresent();
    }

    public static boolean recover(ServerLevel world, PlayerQuestData data) {
        return FerryArchive.find(world, data, false).filter(claim ->
                claim.evidence().record(data, claim.site().road())).isPresent();
    }

    public static boolean requestCopy(ServerLevel world, ServerPlayer player, PlayerQuestData data) {
        return FerryArchive.request(world, player, data);
    }

    private static final String LEAD_DISMISSED = "ferry.v1.lead_dismissed";

    public static void abandonLead(PlayerQuestData data) {
        data.setTradeRouteFlag(LEAD_DISMISSED,true);
    }

    public static boolean canAbandonLead(PlayerQuestData data) {
        return !road(data).isEmpty() && !data.hasTradeRouteFlag(LEAD_DISMISSED)
                && data.getActiveStoryArc() != de.quest.quest.story.StoryArcType.FERRY_ROAD
                && !data.hasStoryCompleted(de.quest.quest.story.StoryArcType.FERRY_ROAD.id());
    }

    public static List<JournalActiveQuest> journal(PlayerQuestData data) {
        String road = road(data);
        if (road.isEmpty() || data.hasTradeRouteFlag(LEAD_DISMISSED)
                && !data.hasStoryCompleted(de.quest.quest.story.StoryArcType.FERRY_ROAD.id())
                || data.getActiveStoryArc() == de.quest.quest.story.StoryArcType.FERRY_ROAD) return List.of();
        var lines = new ArrayList<Component>();
        for (var evidence : FerryEvidence.values())
            if (evidence.known(data, road)) lines.add(text("evidence." + evidence.key));
        if (lines.isEmpty()) lines.add(text("answer.rumour"));
        Component next = objective(data);
        lines.add(next);
        if (canChangeRoad(data) && !data.getTradeRouteString(ALTERNATIVE_ROAD).isEmpty()) lines.add(text("switch_hint"));
        return List.of(new JournalActiveQuest(new TrackerEntry("special:ferry_road", "special", text("title"), next), lines, -1));
    }

    public static Component objective(PlayerQuestData data) {
        String road = road(data);
        for (var required : FerryEvidence.required())
            if (!required.known(data, road)) return text("seek." + required.key);
        String decision = FerryStory.decision(data);
        if (decision.equals("map") || decision.equals("charter")) return text("copy." + decision);
        return text("seek.council");
    }
}
