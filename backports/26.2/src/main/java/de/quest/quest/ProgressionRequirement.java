package de.quest.quest;

import java.util.List;
import net.minecraft.network.chat.Component;

public record ProgressionRequirement(boolean satisfied, Component label, Component next) {
    public ProgressionRequirement(boolean satisfied, Component label) {
        this(satisfied, label, Component.empty());
    }

    public Component line() {
        return Component.literal(satisfied ? "✓ " : "○ ").append(label);
    }

    public static Component join(List<Component> lines) {
        var result = Component.empty();
        for (var line : lines) {
            if (!result.getSiblings().isEmpty()) result.append("\n");
            result.append(line);
        }
        return result;
    }
}
