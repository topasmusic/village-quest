package de.quest.reward;

import de.quest.entity.KingdomNpcEntity;
import de.quest.kingdom.KingdomBuildingService;
import de.quest.kingdom.KingdomNpcService;
import de.quest.kingdom.StoryRewardViews;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class StoryRewardItems extends Item {
    static final int SEAL_DURATION = 20 * 60, SEAL_COOLDOWN = 20 * 60 * 10;
    private static final int WATCH_DURATION = 20 * 90, WATCH_COOLDOWN = 20 * 60 * 10;
    private static final int CREST_DURATION = 20 * 30, CREST_COOLDOWN = 20 * 60 * 10;
    static final int BELL_RADIUS = 48, BELL_DURATION = 20 * 10, BELL_COOLDOWN = 20 * 30;
    private static final int MAX_STAFF = 16;
    private static final HashMap<UUID, Ring> RINGS = new HashMap<>();

    private record Ring(ServerLevel world, long remainingUntil, List<UUID> staff) {}

    private final StoryReward reward;

    public StoryRewardItems(Properties properties, StoryReward reward) {
        super(properties);
        this.reward = reward;
    }

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 10 != 0) return;
            RINGS.entrySet().removeIf(entry -> {
                var player = server.getPlayerList().getPlayer(entry.getKey());
                if (player == null || player.level() != entry.getValue().world() || !player.isAlive() || player.isSpectator()
                        || server.overworld().getGameTime() >= entry.getValue().remainingUntil()) return true;
                for (var id : entry.getValue().staff()) {
                    if (player.level().getEntity(id) instanceof KingdomNpcEntity npc && available(player, npc)) {
                        var pos = npc.position();
                        player.level().sendParticles(player, ParticleTypes.GLOW, true, false, pos.x, npc.getY() + 1.88,
                                pos.z, 2, 0.13, 0.10, 0.13, 0);
                    }
                }
                return false;
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> RINGS.remove(handler.player.getUUID())));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> RINGS.clear());
    }

    @Override public InteractionResult use(Level world, Player user, InteractionHand hand) {
        if (reward == StoryReward.MASTER_BUILDER_HAMMER) return InteractionResult.PASS;
        if (reward == StoryReward.COMPACT_CROWN) return super.use(world, user, hand);
        if (!(user instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        if (!StoryRewardService.canAct(player)) return InteractionResult.FAIL;
        if (reward.boundRelic() && !StoryRewardService.ownsRelic(player, reward, player.getItemInHand(hand))) {
            player.sendSystemMessage(StoryRewardService.text("relic_bound"), true);
            return InteractionResult.FAIL;
        }
        switch (reward) {
            case THREE_SHORES_SEAL -> {
                if (!StoryRewardService.cooldown(player, reward, SEAL_COOLDOWN)) return InteractionResult.FAIL;
                player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, SEAL_DURATION, 0));
                player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, SEAL_DURATION, 0));
                player.sendSystemMessage(StoryRewardService.text("seal_active"), true);
            }
            case RECEPTION_BELL -> {
                if (!StoryRewardService.cooldown(player, reward, BELL_COOLDOWN)) return InteractionResult.FAIL;
                ring(player);
            }
            case LAST_WATCH_LANTERN -> {
                if (!StoryRewardService.cooldown(player, reward, WATCH_COOLDOWN)) return InteractionResult.FAIL;
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, WATCH_DURATION, 0));
                player.sendSystemMessage(StoryRewardService.text("watch_lantern_active"), true);
            }
            case LAST_KINGS_CREST -> {
                if (!StoryRewardService.cooldown(player, reward, CREST_COOLDOWN)) return InteractionResult.FAIL;
                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, CREST_DURATION, 0));
                player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, CREST_DURATION, 0));
                player.sendSystemMessage(StoryRewardService.text("last_kings_crest_active"), true);
            }
            case TRADER_BOOK -> StoryRewardViews.openTradeBook(player);
            default -> { return InteractionResult.PASS; }
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (reward != StoryReward.MASTER_BUILDER_HAMMER) return super.useOn(context);
        if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player) || !StoryRewardService.canAct(player)) return InteractionResult.FAIL;
        if (!de.quest.archive.GuildArchiveService.validateUse(player.level(), player, context.getItemInHand(),
                de.quest.archive.GuildArchiveService.ArchiveItem.MASTER_BUILDER_HAMMER)) return InteractionResult.FAIL;
        KingdomBuildingService.useBuilderHammer(player.level(), player, context.getClickedPos());
        return InteractionResult.SUCCESS;
    }

    private static void ring(ServerPlayer player) {
        var world = player.level();
        var sound = SoundEvents.NOTE_BLOCK_BELL;
        player.connection.send(new ClientboundSoundPacket(sound, SoundSource.PLAYERS, player.getX(), player.getY(),
                player.getZ(), 0.5f, 1.15f, world.getRandom().nextLong()));
        var staff = world.getEntitiesOfClass(KingdomNpcEntity.class, player.getBoundingBox().inflate(BELL_RADIUS),
                npc -> available(player, npc)).stream()
                .sorted(java.util.Comparator.comparingDouble(player::distanceToSqr))
                .limit(MAX_STAFF).map(KingdomNpcEntity::getUUID).toList();
        if (!staff.isEmpty()) RINGS.put(player.getUUID(), new Ring(world,
                world.getServer().overworld().getGameTime() + BELL_DURATION, staff));
        player.sendSystemMessage(staff.isEmpty() ? StoryRewardService.text("bell_empty")
                : StoryRewardService.text("bell_found", staff.size()), true);
    }

    private static boolean available(ServerPlayer player, KingdomNpcEntity npc) {
        var world = player.level();
        return npc.isAlive() && !npc.isRemoved() && !npc.isSleeping() && npc.getTarget() == null
                && player.distanceToSqr(npc) <= (long) BELL_RADIUS * BELL_RADIUS
                && world.hasChunkAt(npc.blockPosition())
                && KingdomNpcService.available(world, npc).filter(person -> person.guest() < 0 && person.visit() == null).isPresent()
                && !KingdomNpcService.refuses(world, player, npc);
    }
}
