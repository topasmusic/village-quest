package de.quest.client.screen;

import static de.quest.network.JourneyPayload.Status.*;
import static org.junit.jupiter.api.Assertions.*;

import de.quest.network.JourneyPayload.Node;
import de.quest.network.JourneyPayload.Path;
import de.quest.network.JourneyPayload.Status;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

final class JourneyChaptersTest {
    @Test void recommendationsFollowStateAndKeepOtherAvailableRowsInTheirChapter() {
        var path = Path.VILLAGE;
        var harvest = row(path, AVAILABLE, "story:failing_harvest");
        var forge = row(path, ACTIVE, "story:silent_forge");
        var claim = row(path, READY, "special:friend:simon:1");
        var repeat = row(path, AVAILABLE, "repeat:daily").recurring();
        var rows = new ArrayList<>(List.of(repeat, harvest, forge, claim));
        assertEquals(List.of(claim, forge), JourneyChapters.recommendations(path, rows));
        Collections.reverse(rows);
        assertEquals(List.of(claim, forge), JourneyChapters.recommendations(path, rows));
        var sections = JourneyChapters.sections(path, rows);
        assertTrue(sections.stream().filter(s -> s.chapter()==JourneyChapters.Chapter.MAIN_STORY)
                .findFirst().orElseThrow().rows().contains(harvest));
        assertEquals(List.of(repeat), JourneyChapters.recommendations(path, List.of(repeat, row(path, LOCKED, "story:blocked"))));
        assertEquals(List.of(harvest, row(path, AVAILABLE, "other")), JourneyChapters.recommendations(path,
                List.of(row(path, AVAILABLE, "other"), harvest)));
    }

    @Test void unknownExpeditionsShareOneSpoilerFreeRowWithoutChangingTheCount() {
        var path = Path.EXPLORER;
        var runeHint = Component.translatable("screen.village-quest.journal.journey.expedition_runes");
        var lesson = row(path, UNKNOWN, "special:ferry_wizard");
        var hiddenA = new Node(path, UNKNOWN, Component.literal("hidden A"), runeHint).identified("explorer:milestone:2");
        var hiddenB = new Node(path, UNKNOWN, Component.literal("hidden B"), runeHint).identified("explorer:expedition:1");
        var rows = List.of(lesson, hiddenA, hiddenB);
        var chapter = JourneyChapters.sections(path, rows).stream()
                .filter(s -> s.chapter()==JourneyChapters.Chapter.EXPEDITIONS).findFirst().orElseThrow();
        assertEquals(2, chapter.total());
        assertEquals(1, chapter.rows().size());
        assertEquals("ui:further_expeditions", chapter.rows().getFirst().id());
        assertEquals("", chapter.rows().getFirst().questId());
        assertEquals(List.of(lesson), JourneyChapters.recommendations(path, rows));
        var found = row(path, AVAILABLE, hiddenB.id());
        assertTrue(JourneyChapters.sections(path,List.of(row(path, COMPLETED, lesson.id()),hiddenA,found)).stream()
                .anyMatch(section -> section.chapter()==JourneyChapters.Chapter.EXPEDITIONS && section.rows().contains(found)));
    }

    @Test void chapterCountIncludesCompletedMilestonesAndRepeatablesStayOutsideTheTotal() {
        var path=Path.KINGDOM;
        var completed=row(path,COMPLETED,"story:other");
        var open=row(path,ACTIVE,"kingdom:field");
        var daily=row(path,AVAILABLE,"repeat:other").recurring();
        var sections=JourneyChapters.sections(path,List.of(completed,open,daily));
        var story=sections.stream().filter(s -> s.chapter()==JourneyChapters.Chapter.KINGDOM_STORIES).findFirst().orElseThrow();
        assertEquals(1,story.done());
        assertEquals(2,story.total());
        assertEquals(List.of(open),story.rows());
        assertEquals(List.of(completed),sections.getLast().rows());
        assertEquals(new JournalScreen.JourneyProgress(1,2),JournalScreen.journeyProgress(List.of(completed,open,daily)));
    }

    private static Node row(Path path, Status status, String id) {
        return new Node(path,status,Component.literal(id),Component.literal("Next objective")).identified(id);
    }
}
