package de.quest.kingdom;

import de.quest.ambient.AmbientAdventurerCombat;
import de.quest.data.QuestState;
import de.quest.registry.ModEntities;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;

/** Bounded native combat around the messenger. Attempts and their disposable enemies do not persist. */
final class CrownCompactsDefence {
    private static final Map<MinecraftServer, Map<UUID, Attempt>> ACTIVE = new WeakHashMap<>();
    private static final int RADIUS = 20;
    private static final int WAVE_HEIGHT_RANGE = 3;
    private static final int WINDOW = 90 * 20;

    private static final class Attempt {
        final UUID id = UUID.randomUUID();
        final UUID realm;
        final UUID organizer;
        final ServerLevel world;
        final BlockPos post;
        final long started;
        final long revision;
        final Set<UUID> joined = new HashSet<>();
        final Set<UUID> fought = new HashSet<>();
        final Map<UUID, Mob> enemies = new HashMap<>();
        int wave;
        int signalTicks;
        long nextWave;

        Attempt(ServerPlayer actor, ServerLevel world, CrownCompacts.Realm realm, BlockPos post) {
            this.realm = realm.id();
            this.organizer = actor.getUUID();
            this.world = world;
            this.post = post;
            this.started = world.getGameTime();
            this.revision = realm.revision();
            joined.add(organizer);
        }
    }

    private CrownCompactsDefence() {}

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(CrownCompactsDefence::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(ACTIVE::remove);
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity.getType() == ModEntities.COMPACT_RAIDER && enemy(world, entity.getUUID()) == null) entity.discard();
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity.getType() != ModEntities.COMPACT_RAIDER) return true;
            if (!(entity.level() instanceof ServerLevel world)) return false;
            var attempt = enemy(world, entity.getUUID());
            var actor = AmbientAdventurerCombat.player(source);
            return validHit(attempt, actor);
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (entity.getType() != ModEntities.COMPACT_RAIDER || damageTaken <= 0 || blocked
                    || !(entity.level() instanceof ServerLevel world)) return;
            var attempt = enemy(world, entity.getUUID());
            var actor = AmbientAdventurerCombat.player(source);
            if (validHit(attempt, actor)) attempt.fought.add(actor.getUUID());
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity.getType() != ModEntities.COMPACT_RAIDER || !(entity.level() instanceof ServerLevel world)) return;
            var attempt = enemy(world, entity.getUUID());
            var actor = AmbientAdventurerCombat.player(source);
            if (validHit(attempt, actor)) {
                attempt.fought.add(actor.getUUID());
                attempt.enemies.remove(entity.getUUID());
            }
        });
    }

    private static boolean validHit(Attempt attempt, ServerPlayer actor) {
        return attempt != null && actor != null && attempt.joined.contains(actor.getUUID())
                && near(attempt, actor) && authorized(attempt, actor);
    }

    private static Attempt enemy(ServerLevel world, UUID entity) {
        var attempts = ACTIVE.get(world.getServer());
        if (attempts == null) return null;
        return attempts.values().stream().filter(attempt -> attempt.world == world && attempt.enemies.containsKey(entity))
                .findFirst().orElse(null);
    }

    static boolean running(ServerLevel world, CrownCompacts.Realm realm) {
        var attempts = ACTIVE.get(world.getServer());
        return attempts != null && attempts.containsKey(realm.id());
    }

    static boolean command(ServerLevel world, ServerPlayer actor, CrownCompacts.Realm realm, BlockPos post, boolean cancel) {
        var attempts = ACTIVE.computeIfAbsent(world.getServer(), ignored -> new HashMap<>());
        var existing = attempts.get(realm.id());
        if (cancel) {
            if (existing == null || !existing.organizer.equals(actor.getUUID())) return false;
            end(attempts, existing, "defence_aborted");
            return true;
        }
        if (world.getDifficulty() == Difficulty.PEACEFUL) {
            actor.sendSystemMessage(CrownCompactsRoad.text("defence_peaceful"));
            return false;
        }
        if (existing != null) {
            if (existing.world != world || !existing.post.equals(post) || existing.joined.size() >= CrownCompacts.MAX_DEFENDERS
                    && !existing.joined.contains(actor.getUUID())) return false;
            existing.joined.add(actor.getUUID());
            actor.sendSystemMessage(CrownCompactsRoad.text("defence_joined"));
            return true;
        }
        if (!CrownCompactsRoad.canOrganize(LivingKingdomsState.get(world.getServer()), actor.getUUID(), realm)) {
            actor.sendSystemMessage(CrownCompactsRoad.text("defence_wait_for_seat"));
            return false;
        }
        if (attempts.size() >= 32) return false;
        var attempt = new Attempt(actor, world, realm, post);
        attempts.put(realm.id(), attempt);
        if (spawnWave(attempt)) return true;
        end(attempts, attempt, "defence_space");
        return false;
    }

    static List<BlockPos> wavePositions(BlockPos post, Predicate<BlockPos> available) {
        return BlockPos.betweenClosedStream(post.offset(-6, -WAVE_HEIGHT_RANGE, -6), post.offset(6, WAVE_HEIGHT_RANGE, 6))
                .map(BlockPos::immutable).filter(pos -> {
                    int x = pos.getX() - post.getX(), z = pos.getZ() - post.getZ();
                    int distance = x * x + z * z;
                    return distance >= 16 && distance <= 36;
                }).filter(available).sorted(Comparator.comparingDouble(pos -> pos.distSqr(post))).toList();
    }

    private static boolean spawnWave(Attempt attempt) {
        var positions = wavePositions(attempt.post, pos -> attempt.world.isPositionEntityTicking(pos)
                && CrownCompactsRoad.safe(attempt.world, pos));
        var occupied = new HashSet<BlockPos>();
        int count = 2;
        for (BlockPos pos : positions) {
            var column = new BlockPos(pos.getX(), 0, pos.getZ());
            if (occupied.contains(column)) continue;
            var raider = ModEntities.COMPACT_RAIDER.create(attempt.world, EntitySpawnReason.EVENT);
            if (raider == null) return false;
            raider.addTag("vq_compacts_attempt_" + attempt.id);
            raider.setCustomName(CrownCompactsRoad.text("defence_raider"));
            raider.snapTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
            if (!attempt.world.noCollision(raider, raider.getBoundingBox())) continue;
            attempt.enemies.put(raider.getUUID(), raider);
            if (!attempt.world.addFreshEntity(raider)) {
                attempt.enemies.remove(raider.getUUID());
                continue;
            }
            occupied.add(column);
            if (--count == 0) {
                announce(attempt, "defence_wave", ++attempt.wave);
                return true;
            }
        }
        return false;
    }

    private static void tick(MinecraftServer server) {
        var attempts = ACTIVE.get(server);
        if (attempts == null || attempts.isEmpty()) return;
        var state = LivingKingdomsState.get(server);
        for (var attempt : new ArrayList<>(attempts.values())) {
            var realm = state.compacts().kingdom(attempt.realm).orElse(null);
            var actor = server.getPlayerList().getPlayer(attempt.organizer);
            long now = attempt.world.getGameTime();
            if (actor == null || realm == null || !near(attempt, actor) || !authorized(attempt, actor)
                    || !CrownCompactsRoad.canOrganize(state, actor.getUUID(), realm)
                    || state.compacts().readOnly() || realm.revision() != attempt.revision
                    || realm.outcome() != null || state.compacts().waypost(attempt.realm).filter(attempt.post::equals).isEmpty()
                    || attempt.world.getDifficulty() == Difficulty.PEACEFUL || now - attempt.started > WINDOW
                    || !CrownCompactsRoad.safe(attempt.world, attempt.post)
                    || !attempt.world.isPositionEntityTicking(attempt.post)
                    || attempt.enemies.values().stream().anyMatch(mob -> mob.isRemoved()
                        || attempt.world.getEntity(mob.getUUID()) != mob || mob.blockPosition().distSqr(attempt.post) > RADIUS * RADIUS)) {
                end(attempts, attempt, "defence_aborted");
                continue;
            }
            if (attempt.enemies.isEmpty()) {
                if (attempt.wave == 2) {
                    attempts.remove(attempt.realm, attempt);
                    if (state.compacts().resolveDefence(realm.id(), realm.revision(), attempt.id, attempt.fought)
                            == CrownCompacts.Result.APPLIED) {
                        actor.sendSystemMessage(CrownCompactsRoad.outcome(CrownCompacts.Outcome.DEFENCE));
                        CrownCompactsProgress.advance(attempt.world, actor);
                        attempt.fought.stream().filter(id -> !id.equals(attempt.organizer))
                                .map(server.getPlayerList()::getPlayer).filter(java.util.Objects::nonNull)
                                .forEach(CrownCompactsProgress::syncDefence);
                        announce(attempt, "defence_success");
                    }
                } else if (attempt.nextWave == 0) {
                    attempt.nextWave = now + 60;
                } else if (now >= attempt.nextWave && !spawnWave(attempt)) {
                    end(attempts, attempt, "defence_space");
                }
                continue;
            }
            boolean atSignal = false;
            for (var raider : attempt.enemies.values()) {
                if (raider.blockPosition().distSqr(attempt.post) <= 2) atSignal = true;
                if (now % 10 != 0) continue;
                var target = attempt.joined.stream().map(server.getPlayerList()::getPlayer)
                        .filter(player -> player != null && near(attempt, player) && authorized(attempt, player)
                                && raider.distanceToSqr(player) <= 36)
                        .min(Comparator.comparingDouble(raider::distanceToSqr)).orElse(null);
                raider.setTarget(target);
                if (target == null) raider.getNavigation().moveTo(attempt.post.getX() + .5,
                        attempt.post.getY(), attempt.post.getZ() + .5, 1.0);
            }
            if (atSignal && ++attempt.signalTicks >= 80) end(attempts, attempt, "defence_signal_lost");
        }
    }

    private static boolean near(Attempt attempt, ServerPlayer player) {
        return player.level() == attempt.world && player.isAlive() && !player.isSpectator()
                && player.blockPosition().distSqr(attempt.post) <= RADIUS * RADIUS;
    }

    private static boolean authorized(Attempt attempt, ServerPlayer actor) {
        var realm = CrownCompactsRoad.activeRealm(attempt.world, actor, LivingKingdomsState.get(attempt.world.getServer()),
                QuestState.get(attempt.world.getServer()).getPlayerData(actor.getUUID()));
        return realm != null && realm.id().equals(attempt.realm) && realm.revision() == attempt.revision;
    }

    private static void end(Map<UUID, Attempt> attempts, Attempt attempt, String message) {
        if (!attempts.remove(attempt.realm, attempt)) return;
        attempt.enemies.values().forEach(Mob::discard);
        announce(attempt, message);
    }

    private static void announce(Attempt attempt, String message, Object... args) {
        for (UUID id : attempt.joined) {
            var player = attempt.world.getServer().getPlayerList().getPlayer(id);
            if (player != null) player.sendSystemMessage(CrownCompactsRoad.text(message, args));
        }
    }
}
