package de.quest.quest.story;

import de.quest.quest.ProgressionRequirement;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public interface StoryArcDefinition {
    StoryArcType type();

    Component title();

    int chapterCount();

    StoryChapterDefinition chapter(int chapterIndex);

    default boolean isUnlocked(ServerLevel world, UUID playerId) {
        return unlockRequirements(world, playerId).stream().allMatch(ProgressionRequirement::satisfied);
    }

    default List<ProgressionRequirement> unlockRequirements(ServerLevel world, UUID playerId) {
        return List.of();
    }

    default boolean shouldShowLockedEntry(ServerLevel world, UUID playerId) {
        return false;
    }

    default Component lockedEntryBody(ServerLevel world, UUID playerId) {
        return Component.empty();
    }
}
