package de.quest.client.screen;

import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.List;

/** Immutable journal content card, independent from rendering and input state. */
record JournalCard(String id, Component title, Component subtitle, List<Component> details,
                   int accent, int cancelAction, java.util.UUID abandonToken, Component abandonNote) {
    JournalCard(String id, Component title, Component subtitle, List<Component> details, int accent, int cancelAction) {
        this(id, title, subtitle, details, accent, cancelAction, null, Component.empty());
    }
    JournalCard {
        var seen = new HashSet<String>();
        details = details.stream().filter(detail -> {
            String text = detail.getString().strip();
            return !text.isEmpty() && seen.add(text);
        }).toList();
    }
}
