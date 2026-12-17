package de.quest.client.hud;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;
import net.minecraft.client.gui.Font;
import org.junit.jupiter.api.Test;

final class QuestTrackerLayoutTest {
    @Test void draggedTrackerClampsToAvailableAreaAndPreservesAnAxisWithNoRoom() {
        var previous = new de.quest.client.config.VillageQuestClientConfig.TrackerPlacement(0.8, 0.75);
        var bounds = new QuestTrackerHud.PanelBounds(128, 8, 100, 60, 8, 200, 0);
        assertTrue(bounds.contains(128, 8));
        assertFalse(bounds.contains(228, 8));
        assertEquals(new de.quest.client.config.VillageQuestClientConfig.TrackerPlacement(0.5, 0.75),
                bounds.placementAt(108, 20, previous));
        assertEquals(0, bounds.placementAt(-100, 20, previous).x());
        assertEquals(1, bounds.placementAt(400, 20, previous).x());
    }

    @Test void completedMaterialKeepsItsStatusAndColorWhenAnotherMaterialIsStillMissing() {
        var group=de.quest.quest.QuestShortObjective.current(List.of(net.minecraft.network.chat.Component.translatable(
                "quest.village-quest.story.failing_harvest.chapter_1.progress",16,16,0,8)));
        var rows=de.quest.quest.QuestShortObjective.rows(group);assertEquals(2,rows.size());
        assertTrue(QuestTrackerHud.isCompletedObjective(rows.get(0)));assertFalse(QuestTrackerHud.isCompletedObjective(rows.get(1)));
        assertEquals(List.of("Title","Wheat","Iron","Honey"),QuestTrackerHud.page(List.of("Title","Wheat","Iron","Honey"),List.of(),4,7000).lines());
    }
    @Test void aMaterialGroupNeverDiscardsItsThirdOrLaterRequirement() {
        var font=mock(Font.class);when(font.width(anyString())).thenAnswer(c -> ((String)c.getArgument(0)).length()*6);
        var group=net.minecraft.network.chat.Component.empty()
                .append("Wheat 20/50\n").append("Iron 10/50\n").append("Honey 0/5\n").append("Hay 0/12");
        for(int width:new int[]{72,220}) {
            var rows=QuestTrackerHud.objectiveLines(font,group,width);
            assertTrue(String.join(" ",rows).contains("Honey"));
            assertTrue(String.join(" ",rows).contains("Hay"));
        }
    }
    @Test void wrappingPreservesTheWholeObjectiveAt720p1080pAndGuiScalesTwoThroughFour() {
        var font=mock(Font.class); when(font.width(anyString())).thenAnswer(c -> ((String)c.getArgument(0)).length()*6);
        for(int viewport:new int[]{1280,1920}) for(int scale:new int[]{2,3,4}) {
            int width=Math.min(220,viewport/scale-36);
            String objective="Bring the supplies to the village Questmaster ".repeat(4).strip();
            var rows=QuestTrackerHud.objectiveLines(font,net.minecraft.network.chat.Component.literal(objective),width);
            assertTrue(rows.size()>2);
            assertEquals(objective,String.join(" ",rows));
            for(var row:rows) assertTrue(font.width(row)<=width);
        }
    }
    @Test void longObjectiveIdentifiersFitTheHudWithoutLosingAnyGlyphs() throws Exception {
        var font=mock(Font.class);when(font.width(anyString())).thenAnswer(c -> ((String)c.getArgument(0)).codePointCount(0,((String)c.getArgument(0)).length())*6);
        var wrap=QuestTrackerHud.class.getDeclaredMethod("wrapText",Font.class,String.class,int.class);wrap.setAccessible(true);
        String original="village_quest_".repeat(60);
        for(int width:new int[]{72,220}) {
            @SuppressWarnings("unchecked") var lines=(List<String>)wrap.invoke(null,font,original,width);
            assertEquals(original,String.join("",lines));
            for(String line:lines) assertTrue(font.width(line)<=width);
        }
    }

    @Test void aCompactHudStepKeepsTheJournalsRouteVillageAndCargo() {
        var goal=net.minecraft.network.chat.Component.translatable("message.village-quest.promise.next.contract",
                2,net.minecraft.network.chat.Component.literal("Rivermead"),net.minecraft.network.chat.Component.literal("Wheat"));
        var compact=de.quest.quest.QuestShortObjective.hud(goal);
        var hud=(net.minecraft.network.chat.contents.TranslatableContents)compact.getContents();
        var journal=(net.minecraft.network.chat.contents.TranslatableContents)goal.getContents();
        assertEquals("quest.village-quest.tracker.promise.contract",hud.getKey());
        assertEquals("message.village-quest.promise.next.contract",journal.getKey());
        assertArrayEquals(journal.getArgs(),hud.getArgs());
    }

    @Test void completedStepWrapsWithoutLosingTextOnNarrowHud() {
        var font=mock(Font.class);
        when(font.width(anyString())).thenAnswer(call -> ((String)call.getArgument(0)).length()*6);
        String objective="Lies die Runen an diesem Ort (1/3).";
        var lines=QuestTrackerHud.recentCompletionLines(font,net.minecraft.network.chat.Component.literal(objective),108);
        assertTrue(lines.size()>1);
        assertEquals("✓ "+objective,String.join(" ",lines));
        assertTrue(lines.stream().allMatch(line->font.width(line)<=108));
    }
}
