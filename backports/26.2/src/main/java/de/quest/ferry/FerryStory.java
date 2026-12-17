package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.quest.QuestCompletionMode;
import de.quest.quest.story.*;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** The chapter remains active across discoveries. Its ending belongs to the reader at the council. */
public final class FerryStory implements StoryArcDefinition, StoryChapterDefinition {
    public static boolean ready(PlayerQuestData data) {
        var road = FerryDiscovery.road(data);
        return FerryEvidence.TOLL.known(data, road) && FerryEvidence.MOVE.known(data, road)
                && FerryEvidence.CHARTER.known(data, road);
    }
    public static boolean hasMap(PlayerQuestData data) { return FerryEvidence.MAP.known(data, FerryDiscovery.road(data)); }
    public static String decision(PlayerQuestData data) {
        String road = FerryDiscovery.road(data);
        return road.isEmpty() ? "" : data.getTradeRouteString(testimonyKey(road));
    }

    private static String testimonyKey(String road) { return "ferry.v1." + road + ".testimony"; }

    public static boolean testify(PlayerQuestData data, String choice) {
        if (!data.storyLanesWritable() || data.getActiveStoryArc(StoryLane.CORE) != StoryArcType.FERRY_ROAD
                || !ready(data) || !decision(data).isEmpty()
                || !(choice.equals("charter") || choice.equals("map") && hasMap(data))) return false;
        String road = FerryDiscovery.road(data);
        data.setTradeRouteString(testimonyKey(road), choice);
        return true;
    }

    @Override public StoryArcType type() { return StoryArcType.FERRY_ROAD; }
    @Override public Component title() { return FerryDiscovery.text("title"); }
    @Override public int chapterCount() { return 1; }
    @Override public StoryChapterDefinition chapter(int index) { return index == 0 ? this : null; }
    @Override public boolean isUnlocked(ServerLevel world, UUID player) {
        return !FerryDiscovery.road(QuestState.get(world.getServer()).getPlayerData(player)).isEmpty();
    }
    @Override public Component offerParagraph1() { return FerryDiscovery.text("offer"); }
    @Override public Component offerParagraph2() { return FerryDiscovery.text("examine"); }
    @Override public List<Component> progressLines(ServerLevel world, UUID player) {
        return List.of(FerryDiscovery.objective(QuestState.get(world.getServer()).getPlayerData(player)));
    }
    @Override public boolean isComplete(ServerLevel world, ServerPlayer player) {
        var data = QuestState.get(world.getServer()).getPlayerData(player.getUUID());
        return ready(data) && List.of("charter", "map").contains(decision(data));
    }
    @Override public QuestCompletionMode completionMode() { return QuestCompletionMode.AUTOMATIC; }
    @Override public StoryChapterCompletion buildCompletion() {
        return new StoryChapterCompletion(title(), FerryDiscovery.text("copy"), Component.empty(), Component.empty(), 0, 0, null, 0, null);
    }
}
