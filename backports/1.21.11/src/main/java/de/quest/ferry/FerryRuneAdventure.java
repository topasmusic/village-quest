package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.economy.CurrencyService;
import de.quest.ferry.FerryAdventureProgress.Finding;
import de.quest.ferry.FerryExpeditions.Route;
import de.quest.network.RuneSightPayload;
import de.quest.network.RuneSightPayload.Answer;
import de.quest.network.Payloads.JournalActionPayload;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class FerryRuneAdventure {
    public static final int PAGE_CROSSING = 1, PAGE_LANGUAGE = 2, PAGE_PATH = 3, PAGE_MAP = 4, PAGE_TREASURE = 5, PAGE_COUNCIL = 6;
    private static final double VIEW_RADIUS_SQ = 14 * 14;
    private static final int VAULT_MAP_NEEDED = 1 << 19;
    private static final String WITNESS = "ferry.adventure.recovery.";

    enum Room { TOLL, INN, VAULT }
    record Surface(BlockPos pos, Direction face, String block) {
        private Surface(int x, int y, int z, Direction face, String block) {
            this(new BlockPos(x, y, z), face, block);
        }
    }
    record Rune(Room room, Finding finding, int page, int symbol, Surface primary, Surface backup) {}
    private record Located(Rune rune, Surface primary, Surface backup) {
        Surface present(ServerLevel world) {
            if (matches(world, primary)) return primary;
            return backup != null && matches(world, backup) ? backup : null;
        }

        Surface trace(ServerLevel world, ServerPlayer player, double reach) {
            if (!world.hasChunkAt(primary.pos()) || backup == null || !world.hasChunkAt(backup.pos())
                    || present(world) != null) return null;
            if (clearTrace(world, player, primary, reach)) return primary;
            return clearTrace(world, player, backup, reach) ? backup : null;
        }

        Surface visible(ServerLevel world, ServerPlayer player) {
            var a=condition(world,primary);
            var b=condition(world,backup);
            boolean nearPrimary=withinView(primary,player);
            boolean nearBackup=withinView(backup,player);
            if (a==RuneRecovery.Surface.USABLE && nearPrimary && visibleFace(world,player,primary.pos(),primary.face())) return primary;
            if (b==RuneRecovery.Surface.USABLE && nearBackup && visibleFace(world,player,backup.pos(),backup.face())) return backup;
            int chosen=RuneRecovery.visibleSurface(a,nearPrimary,b,nearBackup);
            return chosen==0?primary:chosen==1?backup:null;
        }

        Surface clicked(ServerLevel world, BlockHitResult hit) {
            if (primary.pos().equals(hit.getBlockPos()) && primary.face() == hit.getDirection()
                    && condition(world, primary) == RuneRecovery.Surface.USABLE) return primary;
            return backup != null && backup.pos().equals(hit.getBlockPos()) && backup.face() == hit.getDirection()
                    && condition(world, backup) == RuneRecovery.Surface.USABLE ? backup : null;
        }
    }

    static final List<Rune> RUNES = List.of(
            new Rune(Room.TOLL, Finding.FLOOD_MARK, PAGE_CROSSING, 0,
                    new Surface(13, 2, 14, Direction.NORTH, "oxidized_cut_copper"),
                    new Surface(13, 2, 10, Direction.SOUTH, "mossy_stone_bricks")),
            new Rune(Room.INN, Finding.EVACUATION, PAGE_CROSSING, 1,
                    new Surface(3, 6, 15, Direction.EAST, "polished_andesite"),
                    new Surface(6, 6, 16, Direction.NORTH, "bricks")),
            new Rune(Room.VAULT, Finding.WAVE, PAGE_LANGUAGE, 1,
                    new Surface(2, 7, 28, Direction.EAST, "bookshelf"),
                    new Surface(16, 7, 21, Direction.EAST, "tuff_bricks")),
            new Rune(Room.VAULT, Finding.KEY, PAGE_LANGUAGE, 2,
                    new Surface(10, 2, 41, Direction.NORTH, "tuff_bricks"),
                    new Surface(12, 2, 48, Direction.WEST, "tuff_bricks")),
            new Rune(Room.VAULT, Finding.EYE, PAGE_LANGUAGE, 3,
                    new Surface(44, 8, 30, Direction.EAST, "tuff_bricks"),
                    new Surface(51, 8, 32, Direction.WEST, "polished_tuff")),
            new Rune(Room.VAULT, Finding.FIRST_TURN, PAGE_PATH, 1,
                    new Surface(11, 2, 40, Direction.WEST, "tuff_bricks"),
                    new Surface(10, 2, 41, Direction.NORTH, "tuff_bricks")),
            new Rune(Room.VAULT, Finding.SECOND_TURN, PAGE_PATH, 2,
                    new Surface(44, 8, 30, Direction.EAST, "tuff_bricks"),
                    new Surface(51, 8, 32, Direction.WEST, "polished_tuff")),
            new Rune(Room.VAULT, Finding.THIRD_TURN, PAGE_PATH, 3,
                    new Surface(32, 2, 34, Direction.SOUTH, "polished_deepslate"),
                    new Surface(33, 2, 34, Direction.SOUTH, "polished_deepslate")),
            new Rune(Room.VAULT, Finding.MAP_WATER, PAGE_MAP, 4,
                    new Surface(16, 7, 20, Direction.EAST, "tuff"),
                    new Surface(16, 7, 21, Direction.EAST, "tuff_bricks")),
            new Rune(Room.VAULT, Finding.MAP_GATE, PAGE_MAP, 5,
                    new Surface(51, 8, 32, Direction.WEST, "polished_tuff"),
                    new Surface(44, 8, 30, Direction.EAST, "tuff_bricks")),
            new Rune(Room.VAULT, Finding.MAP_STAIRS, PAGE_MAP, 6,
                    new Surface(12, 2, 51, Direction.WEST, "tuff_bricks"),
                    new Surface(12, 2, 53, Direction.WEST, "tuff_bricks")),
            new Rune(Room.VAULT, Finding.COUNTERMAP, PAGE_COUNCIL, 6,
                    new Surface(3, 2, 55, Direction.EAST, "bookshelf"),
                    new Surface(3, 2, 54, Direction.EAST, "bookshelf")),
            new Rune(Room.VAULT, null, PAGE_TREASURE, 7,
                    new Surface(58, 2, 38, Direction.WEST, "polished_basalt"),
                    new Surface(58, 2, 40, Direction.WEST, "polished_tuff"))
    );

    private FerryRuneAdventure() {}

    static void install() {
        var lastVisible = new java.util.HashMap<java.util.UUID, Identifier>();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 10 != 0) return;
            for (var player : server.getPlayerList().getPlayers()) {
                if (!ServerPlayNetworking.canSend(player, RuneSightPayload.ID)) continue;
                var world = player.level();
                List<RuneSightPayload.Mark> marks = List.of();
                if (Level.OVERWORLD.equals(world.dimension()) && player.isAlive() && !player.isSpectator()) {
                    var data = FerryWizard.data(world, player);
                    if (FerryWizard.wearsCirclet(player, data)) {
                        var progress = new FerryAdventureProgress(data);
                        if (server.getTickCount() % 40 == 0) witness(world, player, data, progress);
                        if (server.getTickCount() % 40 != 0 || !replaceLostSite(world, player, progress))
                            marks = visible(world, player, progress);
                        if (marks.isEmpty()) marks = PhaseBAdventure.marks(world,player,data);
                    }
                }
                if (!marks.isEmpty()) {
                    int pulse = server.getTickCount() % 40;
                    if (pulse == 0 || pulse == 10)
                        FerryWizard.guideToRune(world, player, marks.getFirst().point(), pulse == 10);
                    lastVisible.put(player.getUUID(), world.dimension().identifier());
                    ServerPlayNetworking.send(player, new RuneSightPayload(world.dimension().identifier(), marks));
                } else if (lastVisible.remove(player.getUUID()) != null) {
                    ServerPlayNetworking.send(player, new RuneSightPayload(world.dimension().identifier(), List.of()));
                }
            }
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> {
                    var id = handler.player.getUUID();
                    lastVisible.remove(id);
                    ExpeditionAnswerSessions.FERRY.disconnect(server.overworld(), id);
                    ExpeditionAnswerSessions.PHASE_B.disconnect(server.overworld(), id);
                }));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> lastVisible.clear());
    }

    private static List<RuneSightPayload.Mark> visible(ServerLevel world, ServerPlayer player, FerryAdventureProgress progress) {
        var located = nearbyRune(world, player, progress);
        if (located == null) return List.of();
        var support = located.visible(world, player);
        boolean trace = support == null;
        if (trace) support = located.trace(world, player, 5);
        return support == null ? List.of()
                : List.of(new RuneSightPayload.Mark(support.pos(), support.face(), located.rune().symbol(), trace));
    }

    public static boolean inspect(ServerLevel world, ServerPlayer player, BlockHitResult hit) {
        if (!Level.OVERWORLD.equals(world.dimension())) return false;
        var data = FerryWizard.data(world, player);
        var progress = new FerryAdventureProgress(data);
        if (progress.route() == null || !FerryWizard.wearsCirclet(player, data) || !FerryWizard.eligible(world, player)) return false;
        var located = nearbyRune(world, player, progress);
        var support = located == null ? null : located.clicked(world, hit);
        if (support == null || !support.pos().equals(hit.getBlockPos()) || support.face() != hit.getDirection()) return false;
        var trace = FerryDiscovery.trace(world, player, Math.min(5, player.blockInteractionRange()));
        return trace.getType() == HitResult.Type.BLOCK && trace.getBlockPos().equals(support.pos())
                && trace.getDirection() == support.face() && discover(world, player, progress, located.rune(), support);
    }

    private static boolean discover(ServerLevel world, ServerPlayer player, FerryAdventureProgress progress, Rune rune, Surface surface) {
        var finding = rune.finding();
        String message;
        if (finding == null) {
            if (!progress.claim()) return false;
            boolean firstPayout = progress.recordPayout();
            if (firstPayout) CurrencyService.addBalance(world, player.getUUID(), 3 * CurrencyService.CROWN);
            message = firstPayout ? "adventure.treasure_claimed" : "adventure.treasure_already_paid";
        } else {
            if (!progress.observe(finding)) return false;
            message = "adventure.finding." + finding.name().toLowerCase(Locale.ROOT);
        }
        FerryWizard.save(world);
        if (finding == null || finding == Finding.COUNTERMAP)
            de.quest.reward.StoryRewardService.awardAtTurnIn(player, finding == null
                    ? de.quest.reward.StoryReward.THREE_SHORES_SEAL : de.quest.reward.StoryReward.HISTORICAL_SHORE_MAP);
        if (surface != null) fadeRune(world, player, surface);
        player.sendSystemMessage(FerryDiscovery.text(message).copy().append(" ")
                .append(FerryDiscovery.text("adventure." + objectiveKey(page(progress), progress.findings()))));
        return true;
    }

    private static void fadeRune(ServerLevel world, ServerPlayer player, Surface surface) {
        if (ServerPlayNetworking.canSend(player, RuneSightPayload.ID))
            ServerPlayNetworking.send(player, new RuneSightPayload(world.dimension().identifier(), List.of()));
        var face = surface.face();
        var center = Vec3.atCenterOf(surface.pos()).add(0.56 * face.getStepX(), 0.56 * face.getStepY(), 0.56 * face.getStepZ());
        world.sendParticles(player, ParticleTypes.POOF, true, false, center.x, center.y, center.z, 4, 0.09, 0.13, 0.09, 0.025);
        world.sendParticles(player, ParticleTypes.SOUL_FIRE_FLAME, true, false,
                center.x, center.y, center.z, 7, 0.11, 0.15, 0.11, 0.028);
        var chime = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME);
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(chime,
                net.minecraft.sounds.SoundSource.PLAYERS, center.x, center.y, center.z,
                0.55f, 1.3f, world.getRandom().nextLong()));
    }

    private static Located nearbyRune(ServerLevel world, ServerPlayer player, FerryAdventureProgress progress) {
        var key = progress.route();
        if (key == null || !progress.completedLesson()) return null;
        var rune = currentRune(progress);
        if (rune == null) return null;
        var route = FerryExpeditions.get(world.getServer()).route(key);
        if (route == null) return null;
        var located = locate(route, rune);
        if (located == null) return null;
        return withinView(located.primary(), player) || withinView(located.backup(), player) ? located : null;
    }

    private static RuneRecovery.Surface condition(ServerLevel world, Surface face) {
        if (face == null || !world.hasChunkAt(face.pos())) return RuneRecovery.Surface.UNKNOWN;
        var front = face.pos().relative(face.face());
        if (!world.hasChunkAt(front)) return RuneRecovery.Surface.UNKNOWN;
        if (!matches(world, face)) return RuneRecovery.Surface.LOST;
        // A closed door or thin vegetation can be used or moved. A full solid obstruction covers the glyph.
        return world.getBlockState(front).isCollisionShapeFullBlock(world, front)
                ? RuneRecovery.Surface.BLOCKED : RuneRecovery.Surface.USABLE;
    }

    private static void witness(ServerLevel world, ServerPlayer player, PlayerQuestData data, FerryAdventureProgress progress) {
        if (!FerryWizard.eligible(world, player)) return;
        var located = nearbyRune(world, player, progress);
        if (located == null || !RuneRecovery.certifiable(condition(world, located.primary()), condition(world, located.backup()), true)) return;
        var route = FerryExpeditions.get(world.getServer()).route(progress.route());
        var rune = located.rune();
        var stage = rune.room() == Room.VAULT ? route.vault() : route.crossing();
        var layout = stage.layout();
        String clue = clue(rune);
        String evidence = RuneRecovery.witness(progress.route(), layout.origin().asLong(), layout.companion().asLong(), clue);
        if (evidence.equals(data.getTradeRouteString(WITNESS + clue))) return;
        data.setTradeRouteString(WITNESS + clue, evidence);
        FerryWizard.save(world);
        FerryWizard.tell(player, "adventure.recovery_recorded");
    }

    public static boolean canDiscussRecovery(PlayerQuestData data) {
        var progress = new FerryAdventureProgress(data);
        return progress.completedLesson() && progress.route() != null && currentRune(progress) != null;
    }

    /** Only called by a live, validated Odran or innkeeper conversation. */
    public static boolean discussRecovery(ServerLevel world, ServerPlayer player) {
        if (!FerryWizard.eligible(world, player)) return false;
        var data = FerryWizard.data(world, player);
        var progress = new FerryAdventureProgress(data);
        if (!canDiscussRecovery(data)) return false;
        var rune = currentRune(progress);
        var route = FerryExpeditions.get(world.getServer()).route(progress.route());
        var stage = route == null ? null : rune.room() == Room.VAULT ? route.vault() : route.crossing();
        String clue = clue(rune);
        if (stage == null || stage.destination() == null || !RuneRecovery.verifies(data.getTradeRouteString(WITNESS + clue),
                progress.route(), stage.layout().origin().asLong(), stage.layout().companion().asLong(), clue)) {
            return FerryWizard.tell(player, "adventure." + objectiveKey(page(progress), progress.findings()));
        }
        if (!FerryWizard.wearsCirclet(player, data)) return FerryWizard.tell(player, "adventure.feedback.3");
        var located = locate(route, rune);
        var a = condition(world, located.primary());
        var b = condition(world, located.backup());
        if (a == RuneRecovery.Surface.USABLE || b == RuneRecovery.Surface.USABLE)
            return FerryWizard.tell(player, "adventure." + objectiveKey(page(progress), progress.findings()));
        // Unknown at the inn refers to a previously verified, unchanged reservation.
        var accepted = discover(world, player, progress, rune, null);
        if (accepted) {
            data.setTradeRouteString(WITNESS + clue, "");
            FerryWizard.save(world);
            FerryWizard.tell(player, "adventure.recovery_certified");
        }
        return true;
    }

    private static String clue(Rune rune) { return rune.finding() == null ? "treasure" : rune.finding().name(); }

    private static boolean withinView(Surface surface, ServerPlayer player) {
        return surface != null && surface.pos().distToCenterSqr(player.getX(), player.getY(), player.getZ()) <= VIEW_RADIUS_SQ;
    }

    private static boolean replaceLostSite(ServerLevel world, ServerPlayer player, FerryAdventureProgress progress) {
        var key = progress.route();
        if (key == null || !progress.completedLesson()) return false;
        var rune = currentRune(progress);
        if (rune == null) return false;
        var state = FerryExpeditions.get(world.getServer());
        var route = state.route(key);
        if (route == null) return false;
        var stop = rune.room() == Room.VAULT ? FerryExpeditions.Stop.VAULT : FerryExpeditions.Stop.CROSSING;
        var stage = route.at(stop);
        var located = locate(route, rune);
        if (located == null || located.present(world) != null) return false;
        var pos = located.primary().pos();
        if (Math.abs(player.getX() - pos.getX()) > 80 || Math.abs(player.getZ() - pos.getZ()) > 80
                || !FerryPlacement.lostPiece(world, stop, stage.layout(), rune.room())
                || !state.replaceLostSite(key, stop, stage.layout())) return false;
        FerryPlacement.request(world,player,key,stop,FerrySearches.Contact.ODRAN,false);
        return FerryWizard.tell(player, "expedition.replacement");
    }

    static Rune activeRune(int page, Predicate<Finding> found) {
        for (var rune : RUNES) {
            if (rune.page() == page && (rune.finding() == null || !found.test(rune.finding()))) return rune;
        }
        return null;
    }

    private static Rune currentRune(FerryAdventureProgress progress) {
        var recheck = progress.retryFinding();
        if (recheck != null) return RUNES.stream().filter(rune -> rune.finding() == recheck).findFirst().orElse(null);
        return activeRune(page(progress), progress::has);
    }

    public static boolean needsRecheck(int findings) { return (findings & FerryAdventureProgress.RECHECK) != 0; }

    public static boolean seeksRune(int page, int findings) {
        return (findings & VAULT_MAP_NEEDED) == 0
                && (needsRecheck(findings) || activeRune(page, finding -> (findings & 1 << finding.ordinal()) != 0) != null);
    }

    public static String objectiveKey(int page, int findings) {
        if (needsRecheck(findings)) return "recheck." + page;
        if (page == PAGE_LANGUAGE && (findings & VAULT_MAP_NEEDED) != 0) return "collect_vault_map";
        var rune = activeRune(page, finding -> (findings & 1 << finding.ordinal()) != 0);
        return rune == null || rune.finding() == null ? "goal." + page
                : "next." + rune.finding().name().toLowerCase(Locale.ROOT);
    }

    private static Located locate(Route route, Rune rune) {
        var stage = rune.room() == Room.VAULT ? route.vault() : route.crossing();
        var dest = stage.destination();
        if (dest == null) return null;
        var layout = stage.layout();
        var origin = rune.room() == Room.INN ? layout.companion() : layout.origin();
        var rotation = layout.rotation();
        return new Located(rune, transform(rune.primary(), origin, rotation), transform(rune.backup(), origin, rotation));
    }

    private static Surface transform(Surface surface, BlockPos origin, net.minecraft.world.level.block.Rotation rotation) {
        return surface == null ? null : new Surface(origin.offset(surface.pos().rotate(rotation)),
                rotation.rotate(surface.face()), surface.block());
    }

    private static boolean matches(ServerLevel world, Surface surface) {
        return world.hasChunkAt(surface.pos()) && BuiltInRegistries.BLOCK.getKey(world.getBlockState(surface.pos()).getBlock())
                .equals(Identifier.withDefaultNamespace(surface.block()));
    }

    public static void answer(ServerPlayer player, Answer answer) {
        var world = player.level();
        if (!FerryWizard.eligible(world, player) || !ServerPlayNetworking.canSend(player, RuneSightPayload.Journal.ID)) return;
        var data = FerryWizard.data(world, player);
        var progress = new FerryAdventureProgress(data);
        if (progress.route() == null || answer.action() != Answer.OPEN && !progress.ruling().isEmpty()) return;
        int result = 0;
        if (answer.action() != Answer.OPEN) {
            if (!ExpeditionAnswerSessions.FERRY.consume(player, answer.session(), progress.route(), page(progress))) return;
            boolean equipped = FerryWizard.wearsCirclet(player, data);
            boolean retryBefore = progress.retryFinding() != null;
            int packed = answer.packed();
            boolean accepted = equipped && switch (answer.action()) {
                case Answer.ROUTE -> progress.answerRoute(packed);
                case Answer.LANGUAGE -> progress.answerLanguage(packed);
                case Answer.MAP -> progress.assembleMap(List.of(packed & 3, packed >> 2 & 3, packed >> 4 & 3),
                        List.of(packed >> 6 & 3, packed >> 8 & 3, packed >> 10 & 3));
                case Answer.COPY -> copyNearby(world, player, progress);
                default -> false;
            };
            if (accepted) {
                FerryWizard.save(world);
                if (answer.action() == Answer.ROUTE) {
                    FerryWizard.prepareVault(world,player,progress);

                }
                if (answer.action() == Answer.LANGUAGE || answer.action() == Answer.MAP)
                    FerryWizard.tell(player, "adventure." + objectiveKey(page(progress), progress.findings()));
            }
            if (!retryBefore && progress.retryFinding() != null) FerryWizard.save(world);
            if (accepted && answer.action()!=Answer.COPY) {
                ServerPlayNetworking.send(player,new RuneSightPayload.Journal(page(progress),0,4,answer.session()));
                return;
            }
            result = !equipped ? 3 : accepted ? 1 : switch (answer.action()) {
                case Answer.COPY -> 5;
                case Answer.MAP -> 6;
                default -> 2;
            };
        }
        int page = page(progress);
        ServerPlayNetworking.send(player, new RuneSightPayload.Journal(page, displayedFindings(world, data, progress), result,
                ExpeditionAnswerSessions.FERRY.issue(player, progress.route(), page)));
    }

    private static int displayedFindings(ServerLevel world, PlayerQuestData data, FerryAdventureProgress progress) {
        int findings = progress.findings();
        return FerryWizard.wantsVaultMap(world, data) ? findings | VAULT_MAP_NEEDED : findings;
    }

    private static boolean copyNearby(ServerLevel world, ServerPlayer player, FerryAdventureProgress progress) {
        var located = nearbyRune(world, player, progress);
        if (located == null || replaceLostSite(world, player, progress)) return false;
        var trace = located.trace(world, player, Math.min(5, player.blockInteractionRange()));
        return trace != null && discover(world, player, progress, located.rune(), trace);
    }

    static boolean canReadTrace(Vec3 eye, Vec3 centre, Direction face, Vec3 look, double reach) {
        var delta = centre.subtract(eye);
        return delta.lengthSqr() <= reach * reach && delta.lengthSqr() > 0.01
                && delta.dot(new Vec3(face.getStepX(), face.getStepY(), face.getStepZ())) < 0
                && delta.normalize().dot(look) >= 0.90;
    }

    static boolean visibleFace(ServerLevel world,ServerPlayer player,BlockPos point,Direction face) {
        var eye=player.getEyePosition();
        var witness=traceCentre(point,face);
        var delta=witness.subtract(eye);
        if (delta.dot(new Vec3(face.getStepX(),face.getStepY(),face.getStepZ()))>=0) return false;
        return world.clip(new net.minecraft.world.level.ClipContext(eye,witness,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,player))
                .getType()==HitResult.Type.MISS;
    }

    private static boolean clearTrace(ServerLevel world, ServerPlayer player, Surface surface, double reach) {
        var eye = player.getEyePosition();
        var witness = traceCentre(surface.pos(), surface.face());
        if (!canReadTrace(eye, witness, surface.face(), player.getLookAngle(), reach)) return false;
        var sight = world.clip(new net.minecraft.world.level.ClipContext(eye, witness,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        return sight.getType() == HitResult.Type.MISS;
    }

    public static Vec3 traceCentre(BlockPos pos, Direction face) {
        return Vec3.atCenterOf(pos).add(0.55 * face.getStepX(), 0.55 * face.getStepY(), 0.55 * face.getStepZ());
    }

    private static int page(FerryAdventureProgress progress) {
        if (!progress.ruling().isEmpty()) return 7;
        if (!progress.has(Finding.FERRY_ROUTE)) return PAGE_CROSSING;
        if (!progress.has(Finding.LANGUAGE)) return PAGE_LANGUAGE;
        if (!progress.has(Finding.THIRD_TURN)) return PAGE_PATH;
        if (!progress.has(Finding.MAP_ASSEMBLED)) return PAGE_MAP;
        return progress.claimed() ? PAGE_COUNCIL : PAGE_TREASURE;
    }

    public static boolean canAbandon(ServerLevel world, ServerPlayer player, String id) {
        if (!id.startsWith("special:ferry_")) return false;
        var data = FerryWizard.data(world,player);
        return switch (id) {
            case "special:ferry_road" -> FerryDiscovery.canAbandonLead(data);
            case "special:ferry_wizard" -> FerryWizard.lessonActive(data);
            case "special:ferry_adventure" -> new FerryAdventureProgress(data).canAbandonExpedition();
            default -> false;
        };
    }

    public static boolean abandon(ServerLevel world, ServerPlayer player, String id) {
        if (!canAbandon(world, player, id)) return false;
        var data = FerryWizard.data(world,player);
        var progress = new FerryAdventureProgress(data);
        switch (id) {
            case "special:ferry_road" -> FerryDiscovery.abandonLead(data);
            case "special:ferry_wizard" -> FerryWizard.abandonLesson(world, player, progress);
            case "special:ferry_adventure" -> {
                if (!progress.abandonExpedition()) return false;
                ExpeditionAnswerSessions.FERRY.disconnect(world,player.getUUID());
                FerryPlacement.cancelStale(world,player);
            }
            default -> { return false; }
        }
        FerryWizard.save(world);
        return true;
    }

    public static List<JournalActiveQuest> journal(ServerLevel world, PlayerQuestData data) {
        var progress = new FerryAdventureProgress(data);
        if (!progress.ruling().isEmpty()) return List.of();
        if (progress.route() == null || !progress.completedLesson()) {
            if (progress.lesson() == 0 || progress.expeditionAbandoned()) return List.of();
            var goal = FerryDiscovery.text("wizard.goal." + progress.lesson());
            return List.of(new JournalActiveQuest(new TrackerEntry("special:ferry_wizard", "special",
                    FerryDiscovery.text("wizard.title"), goal), List.of(goal,
                    Component.translatable("screen.village-quest.journal.quest_giver",FerryDiscovery.text("wizard.speaker")),
                    de.quest.reward.StoryRewardService.text("preview",Component.translatable("item.village-quest.rune_circlet"))), -1));
        }
        Component goal = FerryDiscovery.text("adventure." + objectiveKey(page(progress), displayedFindings(world, data, progress)));
        var stop=progress.has(Finding.FERRY_ROUTE)?FerryExpeditions.Stop.VAULT:FerryExpeditions.Stop.CROSSING;
        var mapGoal=FerryPlacement.mapObjective(world,data,progress.route(),stop);
        if (mapGoal!=null && !progress.has(Finding.WAVE)) goal=mapGoal;
        var details = new java.util.ArrayList<Component>();
        details.add(goal);
        if (!progress.earnedTreasure()) details.add(de.quest.reward.StoryRewardService.preview(de.quest.reward.StoryReward.THREE_SHORES_SEAL));
        else if (progress.ruling().isEmpty() && !progress.has(Finding.COUNTERMAP))
            details.add(de.quest.reward.StoryRewardService.preview(de.quest.reward.StoryReward.HISTORICAL_SHORE_MAP));
        return List.of(new JournalActiveQuest(new TrackerEntry("special:ferry_adventure", "special",
                FerryDiscovery.text("title"), goal), details, JournalActionPayload.ACTION_FERRY_JOURNAL));
    }

    public static de.quest.network.JourneyPayload.Node journey(PlayerQuestData data, JournalActiveQuest running) {
        var path = de.quest.network.JourneyPayload.Path.EXPLORER;
        var progress = new FerryAdventureProgress(data);
        String milestone = "explorer:milestone:2";
        String archive = "special:ferry_adventure";
        var status = de.quest.network.JourneyPayload.Status.UNKNOWN;
        if (!progress.ruling().isEmpty())
            return new de.quest.network.JourneyPayload.Node(path, de.quest.network.JourneyPayload.Status.COMPLETED,
                    FerryDiscovery.text("title"), Component.empty()).identified(milestone).archived(archive);
        if (running != null) {
            status = progress.claimed() ? de.quest.network.JourneyPayload.Status.READY : de.quest.network.JourneyPayload.Status.ACTIVE;
            return new de.quest.network.JourneyPayload.Node(path, status, running.entry().title(),
                    running.entry().shortObjective(), archive, -1).identified(milestone);
        }
        return new de.quest.network.JourneyPayload.Node(path, status, de.quest.quest.JourneyView.text("unknown"),
                de.quest.quest.JourneyView.text("expedition_runes")).identified(milestone);
    }

    public static List<de.quest.network.JournalArchivePayload.Entry> archive(PlayerQuestData data) {
        var progress=new FerryAdventureProgress(data);
        var completed=new java.util.ArrayList<de.quest.network.JournalArchivePayload.Entry>();
        if (progress.completedLesson()) completed.add(new de.quest.network.JournalArchivePayload.Entry(
                "special:ferry_wizard",FerryDiscovery.text("wizard.title")));
        if (!progress.ruling().isEmpty()) completed.add(new de.quest.network.JournalArchivePayload.Entry(
                "special:ferry_adventure",FerryDiscovery.text("title")));
        return List.copyOf(completed);
    }

    public static boolean canReport(PlayerQuestData data, boolean countermap) {
        var progress = new FerryAdventureProgress(data);
        return progress.claimed() && progress.ruling().isEmpty() && (!countermap || progress.has(Finding.COUNTERMAP));
    }

    public static boolean report(ServerLevel world, PlayerQuestData data, String choice) {
        if (!new FerryAdventureProgress(data).report(choice)) return false;
        FerryWizard.save(world);
        return true;
    }

    public static String ruling(PlayerQuestData data) { return new FerryAdventureProgress(data).ruling(); }

    public static boolean earnedTreasure(PlayerQuestData data) { return new FerryAdventureProgress(data).earnedTreasure(); }

    public static boolean earnedCountermap(PlayerQuestData data) {
        var progress = new FerryAdventureProgress(data);
        return progress.claimed() && progress.has(Finding.COUNTERMAP);
    }

    public static String rulingKey(PlayerQuestData data) {
        var route = new FerryAdventureProgress(data).route();
        return route == null ? "" : "expedition-v3-" + route;
    }

    /** Read-only result for the existing guarded local test campaign. */
    public static int verifiedStep(PlayerQuestData data) {
        var progress = new FerryAdventureProgress(data);
        if (progress.route() == null || !progress.completedLesson()) return 0;
        if (!progress.ruling().isEmpty()) return 7;
        return page(progress);
    }

    public static BlockPos testArrival(ServerLevel world, PlayerQuestData data, boolean vault) {
        var key = new FerryAdventureProgress(data).route();
        if (key == null) return null;
        var route = FerryExpeditions.get(world.getServer()).route(key);
        if (route == null) return null;
        var stage = vault ? route.vault() : route.crossing();
        var dest = stage.destination();
        if (dest == null) return null;
        var offset = vault ? new BlockPos(30, 22, -22) : new BlockPos(10, 1, 1);
        return dest.offset(offset.rotate(stage.layout().rotation()));
    }
}
