package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.AmbientAdventurerEntity;
import de.quest.ferry.FerryAdventureProgress.Finding;
import de.quest.ferry.FerryExpeditions.Stop;
import de.quest.network.ProgressionProtocol;
import de.quest.network.OdranDialogPayload;
import de.quest.network.RuneSightPayload.Lesson;
import de.quest.party.QuestPartyService;
import de.quest.registry.ModEntities;
import de.quest.registry.ModItems;
import de.quest.shrine.OrdinaryDeliveryInventory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class FerryWizard {
    private static final int TRAIL_INTERVAL = 60;
    private static final int TRAIL_CHECK_INTERVAL = 4;
    private static final int TRAIL_ECHO_DELAY = 4;
    private static final int TRIAL_SPARK_INTERVAL = 12;
    private static final DustParticleOptions TRAIL_SPARK = new DustParticleOptions(0x83E4FA, 1.1f);
    private static final DustParticleOptions TRAIL_ECHO = new DustParticleOptions(0x66C4D9, 0.85f);
    private static final String CIRCLET = "ferry.adventure.circlet";
    private static final int MAX_WIZARDS_PER_WORLD = 4;
    private static final int TRIAL_TICKS = 1_200;
    private static final int DIALOG_TICKS = 20 * 120;
    private static final int INTERACTION_COOLDOWN_TICKS = 24;
    private static final Map<ServerLevel, Visits> VISITS = new WeakHashMap<>();

    private record Trial(UUID wizard, BlockPos stone, long expires) {}
    private record Dialog(UUID token, UUID wizard, long expires) {}
    private record VisitKey(UUID player, UUID wizard) {}
    private record Guide(UUID wizard, long nextPulse, boolean echo) {
        Guide afterPulse(long now) {
            return echo ? new Guide(wizard, now + TRAIL_INTERVAL - TRAIL_ECHO_DELAY, false)
                    : new Guide(wizard, now + TRAIL_ECHO_DELAY, true);
        }
    }
    private static final class Visits {
        final Map<Long, UUID> wizards = new HashMap<>();
        final Map<UUID, Trial> trials = new HashMap<>();
        final Map<UUID, Guide> guides = new HashMap<>();
        final Map<UUID, Dialog> dialogs = new HashMap<>();
        final Map<VisitKey, Long> greetings = new HashMap<>();
    }

    private FerryWizard() {}

    static void install() {
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var player = handler.player.getUUID();
            var visits = VISITS.get(server.overworld());
            if (visits != null) {
                visits.dialogs.remove(player);
                visits.greetings.keySet().removeIf(key -> key.player().equals(player));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> showGuidance(server.overworld()));
    }

    public static Component lessonRequirement(ServerPlayer player, PlayerQuestData data) {
        return new FerryAdventureProgress(data).lesson() >= 2 ? Component.empty()
                : Component.translatable("screen.village-quest.questmaster.special.shards.requirement", hasShard(player) ? 1 : 0, 1);
    }

    public static de.quest.network.JourneyPayload.Node journey(ServerPlayer player, PlayerQuestData data,
            de.quest.quest.JournalActiveQuest running) {
        var path = de.quest.network.JourneyPayload.Path.EXPLORER;
        var progress = new FerryAdventureProgress(data);
        var status = de.quest.network.JourneyPayload.Status.UNKNOWN;
        Component title = de.quest.quest.JourneyView.text("unknown");
        Component hint = de.quest.quest.JourneyView.text("odran").append("\n").append(lessonRequirement(player, data));
        var id = "special:ferry_wizard";
        String link = "";
        if (progress.completedLesson()) {
            status = de.quest.network.JourneyPayload.Status.COMPLETED;
            title = FerryDiscovery.text("wizard.title");
            hint = Component.empty();
            link = de.quest.network.JourneyPayload.ARCHIVE + id;
        } else if (running != null) {
            status = de.quest.network.JourneyPayload.Status.ACTIVE;
            title = FerryDiscovery.text("wizard.title");
            hint = running.entry().shortObjective();
            link = running.entry().id();
        } else if (nearbyOffer(player.level(), player)) {
            status = de.quest.network.JourneyPayload.Status.AVAILABLE;
            title = FerryDiscovery.text("wizard.title");
        }
        return new de.quest.network.JourneyPayload.Node(path, status, title, hint, link, -1).identified(id);
    }

    public static void journeyOffers(ServerLevel world, ServerPlayer player, PlayerQuestData data,
                                      List<de.quest.quest.JourneyOpportunityNotifier.Offer> offers) {
        var progress = new FerryAdventureProgress(data);
        boolean hasShard = hasShard(player);
        if (hasShard || progress.lesson() > 0)
            offers.add(new de.quest.quest.JourneyOpportunityNotifier.Offer("odran", FerryDiscovery.text("wizard.speaker"),
                    de.quest.quest.JourneyView.text("odran"), true, progress.lesson() == 0 && nearbyOffer(world, player)));
    }

    private static boolean nearbyOffer(ServerLevel world, ServerPlayer player) {
        var visits = VISITS.get(world);
        return visits != null && hasShard(player) && eligible(world, player) && visits.wizards.values().stream()
                .anyMatch(id -> world.getEntity(id) instanceof AmbientAdventurerEntity wizard
                        && wizard.isAlive() && player.distanceToSqr(wizard) <= 64 * 64);
    }

    static void abandonLesson(ServerLevel world, ServerPlayer player, FerryAdventureProgress progress) {
        progress.resetLesson();
        var visits = VISITS.get(world);
        if (visits != null) {
            visits.trials.remove(player.getUUID());
            visits.guides.remove(player.getUUID());
            visits.dialogs.remove(player.getUUID());
            visits.greetings.keySet().removeIf(key -> key.player().equals(player.getUUID()));
        }
        sendLesson(world,player,BlockPos.ZERO,false);
        save(world);
    }

    public static boolean lessonActive(PlayerQuestData data) {
        int step = new FerryAdventureProgress(data).lesson();
        return step > 0 && step < 3;
    }

    public static boolean guide(ServerLevel world, ServerPlayer player, int villageX, int villageZ, BlockPos inn) {
        if (!eligible(world, player)) return false;
        var data = data(world, player);
        var progress = new FerryAdventureProgress(data);
        if (progress.lesson() < 2 && !hasShard(player)) return tell(player, "wizard.need_shard");
        long village = new BlockPos(villageX, 0, villageZ).asLong();
        if (progress.route() != null && hasCirclet(player, data)) {
            var routes = FerryExpeditions.get(world.getServer());
            var stop=progress.has(Finding.FERRY_ROUTE)?Stop.VAULT:Stop.CROSSING;
            routes.relocateSearch(progress.route(),stop,BlockPos.of(village));
            return navigate(world,player,progress,FerrySearches.Contact.INNKEEPER);
        }
        var visits = VISITS.computeIfAbsent(world, ignored -> new Visits());
        visits.wizards.entrySet().removeIf(entry -> !(world.getEntity(entry.getValue()) instanceof AmbientAdventurerEntity wizard)
                || !wizard.isAlive());
        var existing = visits.wizards.get(village);
        if (existing != null && world.getEntity(existing) instanceof AmbientAdventurerEntity current)
            return startGuidance(world, player, visits, current, progress);
        if (visits.wizards.size() >= MAX_WIZARDS_PER_WORLD) return tell(player, "wizard.wait");
        var camp = safeSpot(world, inn, 6, 14);
        if (camp == null) return tell(player, "wizard.wait");
        var wizard = ModEntities.AMBIENT_ADVENTURER.create(world, EntitySpawnReason.EVENT);
        if (wizard == null) return tell(player, "wizard.wait");
        wizard.initializeRuneWizard();
        wizard.setPos(camp.getX() + 0.5, camp.getY(), camp.getZ() + 0.5);
        if (!world.noCollision(wizard, wizard.getBoundingBox()) || !world.addFreshEntity(wizard))
            return tell(player, "wizard.wait");
        visits.wizards.put(village, wizard.getUUID());
        return startGuidance(world, player, visits, wizard, progress);
    }

    private static boolean startGuidance(ServerLevel world, ServerPlayer player, Visits visits,
                                         AmbientAdventurerEntity wizard, FerryAdventureProgress progress) {
        if (progress.study(0, 1)) save(world);
        long now = world.getGameTime();
        var guide = new Guide(wizard.getUUID(), 0, false);
        if (player.getMainHandItem().is(ModItems.MAGIC_SHARD) && sendTrail(world, player, wizard, false))
            guide = guide.afterPulse(now);
        visits.guides.put(player.getUUID(), guide);
        var hint = FerryDiscovery.text("wizard.location");
        player.sendSystemMessage(hint);
        player.sendSystemMessage(hint, true);
        return true;
    }

    private static void showGuidance(ServerLevel world) {
        var visits = VISITS.get(world);
        long now = world.getGameTime();
        boolean trailTick = now % TRAIL_CHECK_INTERVAL == 0;
        boolean trialTick = now % TRIAL_SPARK_INTERVAL == 0;
        if (visits == null || !(trailTick || trialTick)) return;
        visits.guides.entrySet().removeIf(entry ->
                !(world.getEntity(entry.getValue().wizard()) instanceof AmbientAdventurerEntity wizard) || !wizard.isAlive());
        visits.trials.entrySet().removeIf(entry -> entry.getValue().expires() < now);
        if (now % 20 == 0) {
            visits.dialogs.values().removeIf(dialog -> dialog.expires() < now);
            visits.greetings.values().removeIf(until -> until <= now);
        }
        for (var player : world.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            var guide = visits.guides.get(player.getUUID());
            boolean holdingShard = player.getMainHandItem().is(ModItems.MAGIC_SHARD);
            if (guide != null && trailTick) {
                if (!holdingShard && guide.nextPulse() != 0) {
                    visits.guides.put(player.getUUID(), new Guide(guide.wizard(), 0, false));
                } else if (holdingShard && now >= guide.nextPulse()
                        && world.getEntity(guide.wizard()) instanceof AmbientAdventurerEntity wizard) {
                    boolean sent = sendTrail(world, player, wizard, guide.echo());
                    if (sent || guide.echo()) visits.guides.put(player.getUUID(), guide.afterPulse(now));
                }
            } else if (guide == null && trialTick && holdingShard) {
                var trial = visits.trials.get(player.getUUID());
                if (trial != null && trial.stone().distToCenterSqr(player.position()) <= 12 * 12
                        && new FerryAdventureProgress(data(world, player)).lesson() == 1) {
                    var at = Vec3.atBottomCenterOf(trial.stone()).add(0, 1.33, 0);
                    world.sendParticles(player, ParticleTypes.SOUL_FIRE_FLAME, false, false,
                            at.x, at.y, at.z, 2, 0.08, 0.06, 0.08, 0.004);
                }
            }
        }
    }

    static boolean sendTrail(ServerLevel world, ServerPlayer player, AmbientAdventurerEntity wizard, boolean echo) {
        var start = new Vec3(player.getX(), player.getEyeY() - 0.45, player.getZ());
        var toward = new Vec3(wizard.getX() - start.x, 0, wizard.getZ() - start.z);
        double distance = toward.length();
        if (distance < 2 || distance > 64) return false;
        return sendTrail(world, player, start, toward, distance, echo);
    }

    static void guideToRune(ServerLevel world, ServerPlayer player, BlockPos point, boolean echo) {
        if (point.distToCenterSqr(player.position()) > 100) return;
        var start = new Vec3(player.getX(), player.getEyeY() - 0.45, player.getZ());
        var toward = Vec3.atCenterOf(point).subtract(start);
        double distance = toward.length();
        if (distance >= .7) sendTrail(world, player, start, toward, distance, echo);
    }

    private static boolean sendTrail(ServerLevel world, ServerPlayer player, Vec3 start, Vec3 toward,
                                     double distance, boolean echo) {
        var step = toward.scale(1 / distance);
        double reach = Math.min(2.4, distance);
        var ray = world.clip(new ClipContext(start, start.add(step.scale(reach)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (ray.getType() != HitResult.Type.MISS) reach = start.distanceTo(ray.getLocation()) - 0.15;
        if (reach < 0.55) return false;
        var dust = echo ? TRAIL_ECHO : TRAIL_SPARK;
        for (int i = 1; i <= 3; i++) {
            var spark = start.add(step.scale(reach * i / 3));
            world.sendParticles(player, dust, true, false,
                    spark.x, spark.y, spark.z, echo ? 1 : 2, 0, 0.06, 0, 0);
        }
        return true;
    }

    public static boolean interact(ServerPlayer player, AmbientAdventurerEntity wizard) {
        var world = player.level();
        if (!eligible(world, player) || !close(player, wizard)) return false;
        var visits = VISITS.get(world);
        if (visits == null) return false;
        Long home = null;
        for (var entry : visits.wizards.entrySet()) if (entry.getValue().equals(wizard.getUUID())) home = entry.getKey();
        if (home == null) return false;
        long now = world.getGameTime();
        var contact = new VisitKey(player.getUUID(), wizard.getUUID());
        if (visits.greetings.getOrDefault(contact, Long.MIN_VALUE) > now) return true;
        visits.greetings.put(contact, now + INTERACTION_COOLDOWN_TICKS);
        visits.guides.remove(player.getUUID());
        var data = data(world, player);
        var progress = new FerryAdventureProgress(data);
        if (progress.awaitsLessonAnswer()) {
            sendLesson(world, player, BlockPos.ZERO, false);
            return openDialog(world, player, wizard, OdranDialogPayload.QUESTION);
        }
        if (progress.completedLesson()) {
            if (!hasCirclet(player, data)) return showReward(world, player, wizard, data);
            if (player.isShiftKeyDown() && FerryRuneAdventure.discussRecovery(world, player)) return true;
            if (progress.route() == null && !wearsCirclet(player, data)) return tell(player, "adventure.feedback.3");
            if (progress.route() == null) {
                var checkpoint = progress.checkpointRoute();
                if (progress.attach(checkpoint == null ? sharedRoute(world, player, home) : checkpoint)) save(world);
            }
            return navigate(world,player,progress,FerrySearches.Contact.ODRAN);
        }
        if (!hasShard(player)) return tell(player, "wizard.need_shard");
        var stone = lessonStandingSpot(world, wizard);
        if (stone == null) return tell(player, "wizard.no_room");
        if (progress.study(0, 1)) save(world);
        var surface = stone.below();
        visits.trials.entrySet().removeIf(entry -> entry.getValue().expires() < now);
        visits.trials.put(player.getUUID(), new Trial(wizard.getUUID(), surface, now + TRIAL_TICKS));
        world.sendParticles(player, ParticleTypes.SOUL_FIRE_FLAME, false, false,
                stone.getX() + 0.5, stone.getY() + 0.2, stone.getZ() + 0.5, 8, 0.12, 0.12, 0.12, 0.01);
        return tell(player, "wizard.lesson");
    }

    public static boolean showShard(ServerLevel world, ServerPlayer player, BlockHitResult hit) {
        if (!player.getMainHandItem().is(ModItems.MAGIC_SHARD) || !eligible(world, player)) return false;
        var visits = VISITS.get(world);
        if (visits == null) return false;
        var trial = visits.trials.get(player.getUUID());
        if (trial == null || !trial.stone().equals(hit.getBlockPos()) || trial.expires() < world.getGameTime()) return false;
        if (!(world.getEntity(trial.wizard()) instanceof AmbientAdventurerEntity wizard) || !wizard.isAlive()
                || wizard.distanceToSqr(player) > Lesson.VIEW_DISTANCE * Lesson.VIEW_DISTANCE) return false;
        var trace = FerryDiscovery.trace(world, player, Math.min(5, player.blockInteractionRange()));
        if (trace.getType() != HitResult.Type.BLOCK || !trace.getBlockPos().equals(trial.stone())) return false;
        var progress = new FerryAdventureProgress(data(world, player));
        boolean firstLook = progress.study(1, 2);
        if (!progress.awaitsLessonAnswer()) return false;
        if (firstLook) save(world);
        reveal(world, player, wizard, trial.stone());
        return tell(player, "wizard.shard_shown");
    }

    private static void repeat(ServerLevel world, ServerPlayer player, AmbientAdventurerEntity wizard) {
        var visits = VISITS.get(world);
        var trial = visits.trials.get(player.getUUID());
        if (trial != null && trial.wizard().equals(wizard.getUUID()) && world.hasChunkAt(trial.stone())
                && trial.stone().distSqr(wizard.blockPosition()) <= 25
                && !world.getBlockState(trial.stone()).isAir() && world.getBlockState(trial.stone().above()).isAir()) {
            reveal(world, player, wizard, trial.stone());
        } else {
            var site = lessonStandingSpot(world, wizard);
            if (site == null) { tell(player, "wizard.no_room"); return; }
            reveal(world, player, wizard, site.below());
        }
        tell(player, "wizard.shard_shown");
    }

    private static void reveal(ServerLevel world, ServerPlayer player, AmbientAdventurerEntity wizard, BlockPos stone) {
        VISITS.get(world).trials.put(player.getUUID(), new Trial(wizard.getUUID(), stone, world.getGameTime() + TRIAL_TICKS));
        var center = Vec3.atBottomCenterOf(stone).add(0, 1.65, 0);
        world.sendParticles(player, ParticleTypes.SOUL_FIRE_FLAME, false, false,
                center.x, center.y, center.z, 5, 0.16, 0.08, 0.16, 0.008);
        sendLesson(world, player, stone, true);
    }

    private static void sendLesson(ServerLevel world, ServerPlayer player, BlockPos stone, boolean visible) {
        if (ServerPlayNetworking.canSend(player, Lesson.ID))
            ServerPlayNetworking.send(player, new Lesson(world.dimension().identifier(), stone, visible));
    }

    private static boolean openDialog(ServerLevel world, ServerPlayer player, AmbientAdventurerEntity wizard, int state) {
        if (!ServerPlayNetworking.canSend(player, OdranDialogPayload.ID)) return false;
        var token = UUID.randomUUID();
        if (state == OdranDialogPayload.QUESTION || state == OdranDialogPayload.WRONG)
            VISITS.get(world).dialogs.put(player.getUUID(), new Dialog(token, wizard.getUUID(), world.getGameTime()+DIALOG_TICKS));
        ServerPlayNetworking.send(player, new OdranDialogPayload(token, state));
        return true;
    }

    private static boolean showReward(ServerLevel world, ServerPlayer player, AmbientAdventurerEntity wizard,
                                      PlayerQuestData data) {
        boolean received = hasCirclet(player, data) || giveCirclet(world, player, data, false);
        return openDialog(world, player, wizard, received ? OdranDialogPayload.REWARD : OdranDialogPayload.PENDING);
    }

    public static void handleDialogAction(ServerPlayer player, OdranDialogPayload.Action action) {
        var world = player.level();
        var visits = VISITS.get(world);
        if (visits == null || !eligible(world, player)) return;
        var session = visits.dialogs.get(player.getUUID());
        if (session == null || !session.token().equals(action.session())) return;
        visits.dialogs.remove(player.getUUID());
        if (action.choice() == OdranDialogPayload.Action.CLOSE || session.expires() < world.getGameTime()
                || !(world.getEntity(session.wizard()) instanceof AmbientAdventurerEntity wizard)
                || !visits.wizards.containsValue(wizard.getUUID()) || !close(player, wizard)
                || !wizard.encounterCalm(player)) return;
        var data = data(world, player);
        var progress = new FerryAdventureProgress(data);
        if (!data.storyLanesWritable() || !progress.awaitsLessonAnswer()) return;
        if (action.choice() == OdranDialogPayload.Action.REPEAT) {
            visits.greetings.remove(new VisitKey(player.getUUID(), wizard.getUUID()));
            repeat(world, player, wizard);
            return;
        }
        if (action.choice() != Lesson.WAVE_SYMBOL) {
            openDialog(world, player, wizard, OdranDialogPayload.WRONG);
            return;
        }
        if (!progress.study(2, 3)) return;
        visits.trials.remove(player.getUUID());
        sendLesson(world, player, BlockPos.ZERO, false);
        save(world);
        showReward(world, player, wizard, data);
        de.quest.quest.QuestTrackerService.refresh(world, player);
    }

    static long sharedRoute(ServerLevel world, ServerPlayer player, long village) {
        var members = new ArrayList<>(QuestPartyService.snapshot(player).members());
        members.sort(java.util.Comparator.comparing(QuestPartyService.PartyMemberView::leader).reversed());
        var quests = QuestState.get(world.getServer());
        var routes = FerryExpeditions.get(world.getServer());
        for (var member : members) {
            var other = new FerryAdventureProgress(quests.getPlayerData(UUID.fromString(member.playerId()))).route();
            if (other != null && routes.route(other) != null) return other;
        }
        return routes.open(BlockPos.of(village));
    }

    static boolean navigate(ServerLevel world,ServerPlayer player,FerryAdventureProgress progress,FerrySearches.Contact contact) {
        var key = progress.route();
        if (key == null) return false;
        var sites = FerryExpeditions.get(world.getServer());
        var route = sites.route(key);
        if (route == null) return false;
        Stop stop = progress.has(Finding.FERRY_ROUTE) ? Stop.VAULT : Stop.CROSSING;
        if (stop == Stop.VAULT) sites.requestVault(key);
        route = sites.route(key);
        var stage=route.at(stop);
        if (stage.destination()!=null && mapIssued(data(world,player),key,stop,stage.layout()))
            return replaceMap(world,player,key,stop,stage.layout());
        return FerryPlacement.request(world,player,key,stop,contact,true);
    }

    static void prepareVault(ServerLevel world,ServerPlayer player,FerryAdventureProgress progress) {
        var key = progress.route();
        if (key == null) return;
        var sites = FerryExpeditions.get(world.getServer());
        sites.requestVault(key);
        var route = sites.route(key);
        if (route != null && !hasIssuedVaultMap(world,data(world,player)))
            FerryPlacement.request(world,player,key,Stop.VAULT,FerrySearches.Contact.INNKEEPER,false);
    }

    static void resumePendingMap(ServerLevel world,ServerPlayer player,PlayerQuestData data) {
        var progress=new FerryAdventureProgress(data);
        if (progress.route()==null || !progress.completedLesson()) return;
        var stop=progress.has(Finding.FERRY_ROUTE)?Stop.VAULT:Stop.CROSSING;
        FerryPlacement.restoreReadyMap(world,player,data,progress.route(),stop,
                stop==Stop.VAULT?FerrySearches.Contact.INNKEEPER:FerrySearches.Contact.ODRAN);
    }

    public static boolean vaultMapAvailable(PlayerQuestData data) {
        var progress = new FerryAdventureProgress(data);
        return progress.completedLesson() && progress.route() != null && progress.has(Finding.FERRY_ROUTE)
                && !progress.claimed();
    }

    public static boolean wantsVaultMap(ServerLevel world, PlayerQuestData data) {
        return vaultMapAvailable(data) && !hasIssuedVaultMap(world, data);
    }

    static boolean hasIssuedVaultMap(ServerLevel world, PlayerQuestData data) {
        var progress = new FerryAdventureProgress(data);
        if (progress.has(Finding.WAVE)) return true;
        var key = progress.route();
        if (key == null || !progress.has(Finding.FERRY_ROUTE)) return false;
        var route = FerryExpeditions.get(world.getServer()).route(key);
        return route != null && route.vault().destination() != null
                && mapIssued(data,key,Stop.VAULT,route.vault().layout());
    }

    public static boolean collectVaultMap(ServerLevel world,ServerPlayer player) {
        return collectVaultMap(world,player,null);
    }

    public static boolean collectVaultMap(ServerLevel world,ServerPlayer player,BlockPos newSurvey) {
        if (!eligible(world, player)) return false;
        var data = data(world, player);
        if (!vaultMapAvailable(data)) return false;
        if (!hasCirclet(player, data)) return tell(player, "wizard.goal.3");
        var progress=new FerryAdventureProgress(data);
        if (newSurvey!=null) FerryExpeditions.get(world.getServer()).relocateSearch(progress.route(),Stop.VAULT,newSurvey);
        boolean handled=navigate(world,player,progress,FerrySearches.Contact.INNKEEPER);
        de.quest.quest.QuestTrackerService.refresh(world, player);
        return handled;
    }

    enum MapDelivery { GIVEN, ALREADY, FULL, HELD, CARRIED, WAIT }
    private static final long MAP_REPLACEMENT_DELAY=6_000;
    private static final String LEGACY_MAP_RECEIPT="ferry.adventure.map.";
    private static final String MAP_RECEIPT=de.quest.data.PersonalResetReceipts.PREFIX+LEGACY_MAP_RECEIPT;

    static boolean replaceMap(ServerLevel world,ServerPlayer player,long key,Stop stop,FerryExpeditions.Layout layout) {
        return tell(player,switch(deliverMap(world,player,key,stop,layout,true)) {
            case GIVEN -> "expedition.map_given";
            case CARRIED -> "expedition.map_carried";
            case FULL -> "expedition.inventory_full";
            case WAIT -> "expedition.replacement_wait";
            default -> "expedition.replacement_wait";
        });
    }

    static MapDelivery deliverMap(ServerLevel world,ServerPlayer player,long key,Stop stop,
                                  FerryExpeditions.Layout layout,boolean replacement) {
        if (!OrdinaryDeliveryInventory.recover(player)) return MapDelivery.HELD;
        var data=data(world,player);
        String marker=mapKey(key,stop,layout);
        String receipt=MAP_RECEIPT+marker;
        String last=MAP_RECEIPT+"copy."+marker;
        String mapId=mapReceipt(data,marker);
        boolean issued=!mapId.isEmpty();
        if (issued && !replacement) return MapDelivery.ALREADY;
        if (!issued && replacement) return MapDelivery.WAIT;
        var inventory=player.getInventory();
        MapId held=chartId(player.getOffhandItem(),marker);
        for(int i=0;held==null && i<inventory.getContainerSize();i++) held=chartId(inventory.getItem(i),marker);
        if (held!=null && world.getMapData(held)!=null) {
            if (!issued) {
                data.setTradeRouteString(receipt,Integer.toString(held.id()));
                save(world);
            }
            return MapDelivery.CARRIED;
        }
        if (inventory.getFreeSlot()<0) return MapDelivery.FULL;
        long now=world.getGameTime();
        String previous=data.getTradeRouteString(last);
        if (replacement && !previous.isEmpty()) {
            try {
                if (now-Long.parseLong(previous)<MAP_REPLACEMENT_DELAY) return MapDelivery.WAIT;
            } catch (NumberFormatException invalid) { return MapDelivery.HELD; }
        }
        var target=mapTarget(stop,layout);
        var map=existingMap(world,mapId);
        if (map.isEmpty()) {
            map=MapItem.create(world,target.getX(),target.getZ(),(byte)2,true,true);
            MapItem.renderBiomePreviewMap(world,map);
        }
        var id=map.get(DataComponents.MAP_ID);
        if (id==null) return MapDelivery.HELD;
        MapItemSavedData.addTargetDecoration(map,target,"ferry",MapDecorationTypes.RED_X);
        map.set(DataComponents.ITEM_NAME,FerryPlacement.mapTitle(stop));
        CustomData.update(DataComponents.CUSTOM_DATA,map,tag -> tag.putString("vq_ferry_map",marker));
        var transaction=UUID.randomUUID();
        var chart=map;
        var prepared=OrdinaryDeliveryInventory.begin(player,transaction,() -> inventory.add(chart));
        if (prepared!=OrdinaryDeliveryInventory.Result.READY) return MapDelivery.HELD;
        data.setTradeRouteString(receipt,Integer.toString(id.id()));
        data.setTradeRouteString(last,Long.toString(now));
        return OrdinaryDeliveryInventory.commit(player,transaction)?MapDelivery.GIVEN:MapDelivery.HELD;
    }

    private static BlockPos mapTarget(Stop stop,FerryExpeditions.Layout layout) {
        var local=switch(stop) {
            case CROSSING -> BlockPos.ZERO;
            case VAULT -> new BlockPos(30,25,-25);
            default -> PhaseBAdventureDesign.puzzle(stop,layout).entry();
        };
        return layout.origin().offset(local.rotate(layout.rotation()));
    }

    private static MapId chartId(ItemStack stack,String marker) {
        return stack.is(Items.FILLED_MAP) && marker.equals(stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY)
                .copyTag().getStringOr("vq_ferry_map",""))?stack.get(DataComponents.MAP_ID):null;
    }

    static String mapKey(long route, Stop stop, FerryExpeditions.Layout layout) {
        return route + "/" + stop.name() + "/" + layout.origin().asLong() + "/" + layout.companion().asLong();
    }

    static boolean mapIssued(PlayerQuestData data,long route,Stop stop,FerryExpeditions.Layout layout) {
        return !mapReceipt(data,mapKey(route,stop,layout)).isEmpty();
    }

    private static String mapReceipt(PlayerQuestData data,String marker) {
        String issued=data.getTradeRouteString(MAP_RECEIPT+marker);
        return issued.isEmpty()?data.getTradeRouteString(LEGACY_MAP_RECEIPT+marker):issued;
    }

    public static void preserveLegacyMapReceipts(PlayerQuestData source,PlayerQuestData destination) {
        for (var entry:Map.copyOf(source.getTradeRouteStringState()).entrySet()) {
            String key=entry.getKey();
            if (key.startsWith(LEGACY_MAP_RECEIPT)) {
                String permanent=MAP_RECEIPT+key.substring(LEGACY_MAP_RECEIPT.length());
                if (destination.getTradeRouteString(permanent).isEmpty())
                    destination.setTradeRouteString(permanent,entry.getValue());
            }
        }
    }

    private static ItemStack existingMap(ServerLevel world, String saved) {
        if (saved.isEmpty()) return ItemStack.EMPTY;
        int number;
        try {
            number = Integer.parseInt(saved);
        } catch (NumberFormatException invalid) {
            return ItemStack.EMPTY;
        }
        if (number < 0) return ItemStack.EMPTY;
        var id = new MapId(number);
        if (world.getMapData(id) == null) return ItemStack.EMPTY;
        var map = new ItemStack(Items.FILLED_MAP);
        map.set(DataComponents.MAP_ID, id);
        return map;
    }

    static boolean wearsCirclet(ServerPlayer player, PlayerQuestData data) {
        return validCirclet(player.getItemBySlot(EquipmentSlot.HEAD), player, data);
    }

    private static boolean hasCirclet(ServerPlayer player, PlayerQuestData data) {
        if (wearsCirclet(player, data)) return true;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++)
            if (validCirclet(inventory.getItem(i), player, data)) return true;
        return false;
    }

    private static boolean validCirclet(ItemStack item, ServerPlayer player, PlayerQuestData data) {
        if (!item.is(ModItems.RUNE_CIRCLET)) return false;
        var tag = item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        String binding = data.getTradeRouteString(CIRCLET);
        return !binding.isEmpty() && binding.equals(tag.getStringOr("seal", ""))
                && player.getUUID().toString().equals(tag.getStringOr("reader", ""));
    }

    public static boolean hasCircletProof(ServerPlayer player, ItemStack held) {
        var data = data(player.level(), player);
        if (held != null) return validCirclet(held, player, data);
        return earnedCirclet(data);
    }

    public static boolean earnedCirclet(PlayerQuestData data) {
        return new FerryAdventureProgress(data).completedLesson()
                || data.hasTradeRouteFlag(de.quest.data.PersonalResetReceipts.PREFIX + "ferry.circlet");
    }

    private static boolean giveCirclet(ServerLevel world, ServerPlayer player, PlayerQuestData data) {
        return giveCirclet(world, player, data, true);
    }

    private static boolean giveCirclet(ServerLevel world, ServerPlayer player, PlayerQuestData data, boolean announce) {
        if (!data.storyLanesWritable() || player.getInventory().getFreeSlot() < 0) {
            if (announce) tell(player, "expedition.inventory_full");
            return false;
        }
        String seal = UUID.randomUUID().toString();
        var circlet = new ItemStack(ModItems.RUNE_CIRCLET);
        CustomData.update(DataComponents.CUSTOM_DATA, circlet, tag -> {
            tag.putString("seal", seal);
            tag.putString("reader", player.getUUID().toString());
        });
        var receipt=UUID.randomUUID();
        var result=de.quest.shrine.OrdinaryDeliveryInventory.begin(player,receipt,()->player.getInventory().add(circlet));
        if (result!=de.quest.shrine.OrdinaryDeliveryInventory.Result.READY) {
            if (announce && result==de.quest.shrine.OrdinaryDeliveryInventory.Result.HELD)
                player.sendSystemMessage(Component.translatable("reward.village-quest.delivery_held"),false);
            return false;
        }
        data.setTradeRouteString(CIRCLET, seal);
        de.quest.data.PersonalResetReceipts.record(data, "ferry.circlet");
        if (!de.quest.shrine.OrdinaryDeliveryInventory.commit(player,receipt)) return false;
        var name = Component.translatable("item.village-quest.rune_circlet").withStyle(net.minecraft.ChatFormatting.AQUA);
        if (announce) player.sendSystemMessage(Component.translatable("quest.village-quest.ferry.wizard.circlet_acquired", name), true);
        return true;
    }

    private static boolean hasShard(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++)
            if (inventory.getItem(i).is(ModItems.MAGIC_SHARD)) return true;
        return false;
    }

    static BlockPos safeSpot(ServerLevel world, BlockPos around, int near, int far) {
        for (int distance = near; distance <= far; distance += 2) {
            for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var point = around.relative(direction, distance);
                if (!world.hasChunkAt(point) || !world.getWorldBorder().isWithinBounds(point)) continue;
                var feet = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, point);
                if (Math.abs(feet.getY() - around.getY()) <= 2 && world.getBlockState(feet).isAir()
                        && world.getBlockState(feet.above()).isAir() && world.getFluidState(feet.below()).isEmpty()
                        && world.getBlockState(feet.below()).isFaceSturdy(world, feet.below(), net.minecraft.core.Direction.UP))
                    return feet;
            }
        }
        return null;
    }

    private static BlockPos lessonStandingSpot(ServerLevel world, AmbientAdventurerEntity wizard) {
        var position = wizard.blockPosition();
        var site = safeSpot(world, position, 2, 4);
        if (site != null) return site;
        var floor = position.below();
        return world.hasChunkAt(floor) && world.getBlockState(position).isAir()
                && world.getFluidState(floor).isEmpty()
                && world.getBlockState(floor).isFaceSturdy(world, floor, net.minecraft.core.Direction.UP) ? position : null;
    }

    private static boolean close(ServerPlayer player, AmbientAdventurerEntity wizard) {
        return wizard.isRuneWizard() && wizard.isAlive() && player.distanceToSqr(wizard) <= 25 && player.hasLineOfSight(wizard);
    }

    static boolean eligible(ServerLevel world, ServerPlayer player) {
        return Level.OVERWORLD.equals(world.dimension()) && world.getServer().isSameThread() && player.level() == world
                && player.isAlive() && !player.isSpectator() && ProgressionProtocol.require(player);
    }

    static PlayerQuestData data(ServerLevel world, ServerPlayer player) {
        return QuestState.get(world.getServer()).getPlayerData(player.getUUID());
    }

    static void save(ServerLevel world) { QuestState.get(world.getServer()).setDirty(); }

    static boolean tell(ServerPlayer player,String key,Object... arguments) {
        player.sendSystemMessage(FerryDiscovery.text(key,arguments));
        return true;
    }
}
