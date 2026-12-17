package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.village.LivingVillageNetworkState;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Short remarks from staff that the existing loaded NPC worklist is already observing. */
final class VillagePulse {
    private static final String SUPPLY_HEARD = "kingdoms.pulse.supply";
    private static final String EXPLORATION_HEARD = "kingdoms.pulse.exploration";
    private static final String TEXT = "message.village-quest.pulse.";

    private VillagePulse() {}

    static void observe(ServerLevel world, LivingKingdomsState state, KingdomNpcEntity npc,
                        KingdomPersonRegistry.View person, KingdomAnchorRegistry.AnchorView anchor, long now) {
        var role = person.role();
        if (world != world.getServer().overworld() || state.readOnly() || person.visit() != null || person.guest() >= 0
                || role == KingdomPersonRegistry.Role.MARKET_TRADER || !npc.isAlive() || npc.isRemoved()
                || npc.isSleeping() || npc.hurtTime > 0
                || npc.getLastHurtByMob() != null && npc.tickCount - npc.getLastHurtByMobTimestamp() < 200
                || npc.getTarget() != null || !state.anchors().mayContinue(anchor.id(), now)
                || npc.blockPosition().distSqr(anchor.position()) > 256) return;
        var listeners = NpcSpeechService.nearbyListeners(world, npc);
        if (listeners.isEmpty()) return;
        var quests = QuestState.get(world.getServer());
        boolean cooperation = false;
        boolean shortage = false;
        for (ServerPlayer listener : listeners) {
            if (listener.hurtTime > 0 || listener.getLastHurtByMob() != null
                    && listener.tickCount - listener.getLastHurtByMobTimestamp() < 200) continue;
            var data = quests.getPlayersView().get(listener.getUUID());
            if (data == null) continue;
            var village = person.village();
            var project = KingdomProjectReactions.completed(state, quests.kingdomProjects(), data, listener.getUUID(), village, role, now);
            if (project != null) {
                if (NpcSpeechService.nearbyLine(world, listener, npc, project.line())) {
                    project.remember(data);
                    quests.setDirty();
                    cooperation = true;
                }
                continue;
            }
            if (role != KingdomPersonRegistry.Role.STOREKEEPER) continue;
            var drawing = InnDrawingProgress.read(data);
            if (drawing != null && drawing.stage() == InnDrawingProgress.Stage.COMPLETE
                    && village.equals(drawing.village()) && drawing.matches(state.innDrawing().binding())
                    && !drawing.id().toString().equals(data.getTradeRouteString(EXPLORATION_HEARD))) {
                if (NpcSpeechService.nearbyLine(world, listener, npc, Component.translatable(TEXT + "exploration", drawing.name()))) {
                    data.setTradeRouteString(EXPLORATION_HEARD, drawing.id().toString());
                    quests.setDirty();
                }
                continue;
            }
            var supply = KingdomMarketDemandService.snapshot(state, quests, LivingVillageNetworkState.get(world.getServer()), listener.getUUID(), village);
            if (supply == null) continue;
            String event = village + "/" + supply.cyclesCompleted() + "/" + supply.condition().key();
            if (alreadyHeard(data, event)) continue;
            var line = Component.translatable(TEXT + "supply." + supply.condition().key(), supply.need().label());
            if (supply.support() < 40) {
                var tip = Component.translatable(TEXT + "supply_help");
                line.append(" ").append(tip);
            }
            if (NpcSpeechService.nearbyLine(world, listener, npc, line)) {
                rememberSupply(data, event);
                quests.setDirty();
                shortage |= supply.support() < 40;
            }
        }
        if (cooperation) VillageMoment.markCooperation(world, state, npc, person);
        else if (shortage) VillageMoment.checkStores(world, state, npc, anchor);
    }

    static boolean alreadyHeard(PlayerQuestData data, String event) {
        return Arrays.asList(recentSupply(data)).contains(event);
    }

    static void rememberSupply(PlayerQuestData data, String event) {
        var heard = new ArrayList<>(Arrays.asList(recentSupply(data)));
        heard.removeIf(row -> row.isEmpty() || row.equals(event));
        heard.addFirst(event);
        data.setTradeRouteString(SUPPLY_HEARD, String.join(";", heard.stream().limit(16).toList()));
    }

    private static String[] recentSupply(PlayerQuestData data) {
        var saved = data.getTradeRouteString(SUPPLY_HEARD);
        return saved.length() <= 2048 ? saved.split(";") : new String[0];
    }
}
