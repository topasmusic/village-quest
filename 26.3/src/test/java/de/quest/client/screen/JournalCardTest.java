package de.quest.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

final class JournalCardTest {
    @Test void repeatedObjectiveIsDisplayedOnceAndDistinctProgressIsPreserved() {
        var objective = Component.literal("Supply the builder's crate");
        var description = Component.translatableWithFallback("test.journal.crate", objective.getString());
        var progress = Component.literal("Stone Bricks: 1 / 6");
        var card = new JournalCard("hall", Component.literal("A Legacy for the Ages"),
                Component.literal("Construction"), List.of(objective, description, progress, objective), 0, -1);

        assertEquals(List.of(objective, progress), card.details());
    }

    @org.junit.jupiter.api.Test void splitCurrentAndProgressRowsKeepCompletedMaterialsOnlyOnce() throws Exception {
        var previous=net.minecraft.locale.Language.getInstance();
        try {
            net.minecraft.locale.Language.inject(JournalV3RenderPreviewTest.language("en_us"));
            var pair=Component.translatable("quest.village-quest.daily.wheat.progress",12,32,4,4);
            var current=de.quest.quest.QuestShortObjective.current(List.of(pair));
            var rendered=new java.util.HashSet<String>();
            var rows=JournalScreen.uniqueObjectiveRows(List.of(current),rendered);
            org.junit.jupiter.api.Assertions.assertEquals(2,rows.size());
            org.junit.jupiter.api.Assertions.assertTrue(de.quest.quest.QuestObjectiveProgress.complete(rows.getLast()));
            org.junit.jupiter.api.Assertions.assertTrue(JournalScreen.uniqueObjectiveRows(List.of(pair),rendered).isEmpty());
        } finally {
            net.minecraft.locale.Language.inject(previous);
        }
    }
}
