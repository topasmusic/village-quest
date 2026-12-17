package de.quest.content.story;

import de.quest.data.QuestState;
import de.quest.kingdom.CrownCompactsProgress;
import de.quest.kingdom.CrownCompactsRoad;
import de.quest.kingdom.LivingKingdomsState;
import de.quest.quest.QuestCompletionMode;
import de.quest.quest.story.StoryArcDefinition;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryChapterCompletion;
import de.quest.quest.story.StoryChapterDefinition;
import de.quest.quest.story.StoryQuestService;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class CrownCompactsStoryArc implements StoryArcDefinition {
    private static final String TEXT = "quest.village-quest.story.crowns_and_compacts.";
    private final List<StoryChapterDefinition> chapters = List.of(new Chapter(1), new Chapter(2), new Chapter(3), new Chapter(4));

    @Override public StoryArcType type() { return CrownCompactsProgress.ARC; }
    @Override public Component title() { return Component.translatable(TEXT + "title"); }
    @Override public int chapterCount() { return chapters.size(); }
    @Override public StoryChapterDefinition chapter(int index) {
        return index < 0 || index >= chapters.size() ? null : chapters.get(index);
    }
    @Override public boolean isUnlocked(ServerLevel world, UUID player) {
        return CrownCompactsProgress.unlocked(QuestState.get(world.getServer()).getPlayerData(player))
                && !LivingKingdomsState.get(world.getServer()).compacts().readOnly();
    }

    @Override public List<de.quest.quest.ProgressionRequirement> unlockRequirements(ServerLevel world, UUID player) {
        var data = QuestState.get(world.getServer()).getPlayerData(player);
        return List.of(new de.quest.quest.ProgressionRequirement(data.hasStoryCompleted(StoryArcType.LIVING_KINGDOMS.id()),
                        de.quest.quest.JourneyView.text("require.story", StoryQuestService.definition(StoryArcType.LIVING_KINGDOMS).title()),
                        de.quest.quest.JourneyView.text("complete_story", StoryQuestService.definition(StoryArcType.LIVING_KINGDOMS).title())),
                new de.quest.quest.ProgressionRequirement(!LivingKingdomsState.get(world.getServer()).compacts().readOnly(),
                        de.quest.quest.JourneyView.text("require.shared_records")));
    }

    private record Chapter(int number) implements StoryChapterDefinition {
        private Component part(String key) { return Component.translatable(TEXT + "chapter_" + number + "." + key); }
        @Override public Component title() { return part("title"); }
        @Override public Component offerParagraph1() { return part("offer"); }
        @Override public Component offerParagraph2() { return part("objective"); }
        @Override public List<Component> progressLines(ServerLevel world, UUID player) {
            var state = LivingKingdomsState.get(world.getServer());
            var data = QuestState.get(world.getServer()).getPlayerData(player);
            var seat = state.village(CrownCompactsProgress.seat(data)).orElse(null);
            var next = CrownCompactsProgress.ready(data, state.compacts(), number - 1) ? part("complete")
                    : number == 3 ? CrownCompactsRoad.objective(data, state, player)
                    : CrownCompactsProgress.councilObjective(data,state,number);
            var lines = new java.util.ArrayList<Component>(3);
            if (seat != null) lines.add(Component.translatable(TEXT + "seat", seat.name()));
            if (number >= 3 && CrownCompactsProgress.defended(state, data, player))
                lines.add(Component.translatable(TEXT + "defence_credit"));
            lines.add(next);
            return List.copyOf(lines);
        }
        @Override public Component shortObjective(ServerLevel world, UUID player, List<Component> progress) {
            return progress.isEmpty() ? part("objective") : progress.getLast();
        }
        @Override public boolean isComplete(ServerLevel world, ServerPlayer player) {
            return CrownCompactsProgress.ready(QuestState.get(world.getServer()).getPlayerData(player.getUUID()),
                    LivingKingdomsState.get(world.getServer()).compacts(), number - 1);
        }
        @Override public StoryChapterCompletion buildCompletion() {
            return new StoryChapterCompletion(title(), part("complete"), Component.empty(), Component.empty(), 0, 0, null, 0, null);
        }
        @Override public QuestCompletionMode completionMode() { return QuestCompletionMode.AUTOMATIC; }
    }
}
