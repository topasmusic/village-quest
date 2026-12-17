package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import org.junit.jupiter.api.Test;

final class InnQuestChoicesTest {
    @Test void beraCanOfferHallDedicationAndASeparateNewSpecialistQuest() {
        var conversation = action("Dedicate the Hall", "/vq local_story speaker hall_bless").copy()
                .append(action("Learn about this quest", "/vq local_story speaker lw2_offer_bera"));
        var menu = InnQuestChoices.menu(conversation, true);
        assertNotNull(menu);
        assertEquals(2, menu.choices().size());
        var specialist = menu.choices().stream().filter(choice -> choice.command().endsWith("lw2_offer_bera"))
                .findFirst().orElseThrow();
        assertEquals(de.quest.network.InnQuestChoicesPayload.Kind.NEW, specialist.kind());
        assertEquals("message.village-quest.living_world_ii.bera.title", specialist.title().getString());
    }

    @Test void multipleDistinctChoicesMoveToTheMenuButSingleChoicesStayInChat() {
        var wizard = action("Ask about Odran", "/vq local_story speaker ferry.village.wizard.wizard");
        var road = action("Ask about the ford", "/vq local_story speaker ferry.village.unknown.rumour");
        var greeting = Component.literal("Welcome.");
        assertNull(InnQuestChoices.menu(greeting));
        assertNull(InnQuestChoices.menu(greeting.copy().append(wizard).append(wizard)));
        var conversation = greeting.copy().append(wizard).append(road);
        var menu = InnQuestChoices.menu(conversation);
        assertNotNull(menu);
        assertEquals(2, menu.choices().size());
        assertEquals("quest.village-quest.ferry.wizard.title", menu.choices().getFirst().title().getString());
        assertEquals("Ask about Odran", menu.choices().getFirst().action().getString());
        assertEquals("/vq local_story speaker ferry.village.unknown.rumour", menu.choices().get(1).command());
        assertEquals("Welcome.", InnQuestChoices.withoutChoices(conversation).getString());
    }

    @Test void ungroupedTopicsKeepTheirCompleteLabel() {
        var choice = new de.quest.network.InnQuestChoicesPayload.Choice(
                Component.literal("Ask about the board").append(" details"), "/vq local_story speaker board");
        assertEquals("Ask about the board details", choice.title().getString());
        assertEquals("", choice.action().getString());
    }

    @Test void aSingleOdranChoiceDisplaysItsRequirementAndKeepsItsOwnCommand() {
        var command = "/vq local_story speaker ferry.village.wizard.wizard";
        var requirement = Component.literal("Magic Shards: 0/1");
        var wizard = action("Ask about Odran", command).copy()
                .withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(requirement)));
        var menu = InnQuestChoices.menu(Component.literal("Welcome").append(wizard));
        assertNotNull(menu);
        assertEquals(1, menu.choices().size());
        assertEquals(command, menu.choices().getFirst().command());
        assertEquals("Ask about Odran", menu.choices().getFirst().action().getString());
        assertEquals(requirement, menu.choices().getFirst().requirement());
    }

    private static Component action(String label, String command) {
        return Component.literal(label).withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand(command)));
    }
}
