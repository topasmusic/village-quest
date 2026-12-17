package de.quest.data;

import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryLane;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

final class StoryLaneMigrationTest {
    private final UUID owner = UUID.randomUUID();

    @Test void activePauseAndRewardReceiptsSurviveTwoNativeRoundTrips() {
        var state = QuestState.fromNbt(new CompoundTag());
        var arc = StoryArcType.SILENT_FORGE;
        var data = state.getPlayerData(owner);
        data.setActiveStoryArc(StoryLane.CORE, arc);
        data.setStoryChapterProgress(arc.id(), 2);
        data.setStoryInt("saved_work", 18);
        PersonalResetReceipts.storyPaidThrough(data, arc, 2);
        assertTrue(data.setStoryPaused(arc, 2, true));
        for (int i = 0; i < 2; i++) {
            state = QuestState.fromNbt(QuestState.toNbt(state));
            data = state.getPlayerData(owner);
            assertTrue(data.isStoryPaused(arc));
            assertEquals(18, data.getStoryInt("saved_work"));
            assertTrue(PersonalResetReceipts.storyPaid(data, arc, 1));
        }
        assertTrue(data.setStoryPaused(arc, 2, false));
        assertFalse(QuestState.fromNbt(QuestState.toNbt(state)).getPlayerData(owner).isStoryPaused(arc));
    }

    private CompoundTag legacy(int chapter) {
        var state = QuestState.fromNbt(new CompoundTag());
        var data = state.getPlayerData(owner);
        data.setStoryChapterProgress("living_kingdoms", chapter);
        data.setStoryFlag("story_ready_living_kingdoms_" + chapter, true);
        data.setStoryInt("guild_town.saved", 31);
        data.setStoryInt("classic_saved", 19);
        data.setTradeRouteString("kingdoms.story.target", UUID.randomUUID().toString());
        data.setTradeRouteInt("kingdoms.story.target_epoch", 9);
        data.setTradeRouteFlag("kingdoms.story.deed.saved", true);
        PersonalResetReceipts.storyPaidThrough(data, StoryArcType.LIVING_KINGDOMS, chapter);
        var root = QuestState.toNbt(state);
        var manager = root.getCompoundOrEmpty("questManager");
        manager.remove("storyLaneFormat");
        manager.remove("kingdomStoryActive");
        manager.remove("storyActive");
        var active = new ListTag();
        var row = ownerRow();
        row.putString("v", "living_kingdoms");
        active.add(row);
        manager.put("activeStoryArc", active);
        return root;
    }

    private CompoundTag ownerRow() {
        var row = new CompoundTag();
        row.putString("id", owner.toString());
        return row;
    }

    @ParameterizedTest @ValueSource(ints = {0,1,2,3,4})
    void legacyMovesBeforeSanitizationAndSurvivesTwoNativeRoundTrips(int chapter) {
        var root = legacy(chapter);
        var oldManager = root.getCompoundOrEmpty("questManager");
        var state = QuestState.fromNbt(root);
        for (int round = 0; round < 2; round++) {
            var data = state.getPlayerData(owner);
            assertNull(data.getActiveStoryArc());
            assertTrue(data.isKingdomStoryActive());
            assertEquals(chapter, data.getStoryChapterProgress("living_kingdoms"));
            assertTrue(data.hasTradeRouteFlag("kingdoms.story.ready." + chapter));
            assertFalse(data.hasStoryFlag("story_ready_living_kingdoms_" + chapter));
            assertEquals(31, data.getStoryInt("guild_town.saved"));
            assertEquals(19, data.getStoryInt("classic_saved"));
            assertEquals(chapter > 0, PersonalResetReceipts.storyPaid(data, StoryArcType.LIVING_KINGDOMS, 0));
            var saved = QuestState.toNbt(state);
            var manager = saved.getCompoundOrEmpty("questManager");
            assertEquals(2, manager.getIntOr("storyLaneFormat", -1));
            assertFalse(manager.contains("activeStoryArc"));
            assertFalse(manager.contains("kingdomStoryActive"));
            assertEquals("living_kingdoms", manager.getListOrEmpty("storyActive")
                    .getCompoundOrEmpty(0).getStringOr("arc", ""));
            assertEquals(oldManager.get("tradeRouteStrings"), manager.get("tradeRouteStrings"));
            assertEquals(oldManager.get("tradeRouteInts"), manager.get("tradeRouteInts"));
            assertEquals(root.get("vanillaRewards"), saved.get("vanillaRewards"));
            state = QuestState.fromNbt(saved);
        }
    }

    @Test void formatOneRetainsParallelStoryBindingChapterAndReceipt() {
        var root = legacy(3);
        var manager = root.getCompoundOrEmpty("questManager");
        manager.putInt("storyLaneFormat", 1);
        var kingdom = new ListTag();
        kingdom.add(ownerRow());
        manager.put("kingdomStoryActive", kingdom);
        manager.getListOrEmpty("activeStoryArc").getCompoundOrEmpty(0).putString("v", "night_bells");
        var state = QuestState.fromNbt(root);
        for (int round = 0; round < 2; round++) {
            var data = state.getPlayerData(owner);
            assertTrue(state.storyLanesWritable());
            assertEquals(StoryArcType.NIGHT_BELLS, data.getActiveStoryArc(StoryLane.CORE));
            assertEquals(StoryArcType.LIVING_KINGDOMS, data.getActiveStoryArc(StoryLane.KINGDOM));
            assertEquals(3, data.getStoryChapterProgress("living_kingdoms"));
            assertEquals(9, data.getTradeRouteInt("kingdoms.story.target_epoch"));
            assertTrue(PersonalResetReceipts.storyPaid(data, StoryArcType.LIVING_KINGDOMS, 2));
            state = QuestState.fromNbt(QuestState.toNbt(state));
        }
    }

    @Test void formatTwoLoadsEachArcIntoItsLaneAndKeepsOldCompletion() {
        var root = formatTwo("crowns_and_compacts", "night_bells");
        var manager = root.getCompoundOrEmpty("questManager");
        var completed = new ListTag();
        var entry = ownerRow();
        entry.putString("key", "living_kingdoms");
        completed.add(entry);
        manager.put("storyCompletedEntries", completed);
        var state = QuestState.fromNbt(root);
        for (int round = 0; round < 2; round++) {
            var data = state.getPlayerData(owner);
            assertTrue(state.storyLanesWritable());
            assertEquals("crowns_and_compacts", data.getActiveStoryArc(StoryLane.KINGDOM).id());
            assertEquals(StoryArcType.NIGHT_BELLS, data.getActiveStoryArc(StoryLane.CORE));
            assertTrue(data.hasStoryCompleted("living_kingdoms"));
            assertFalse(data.isKingdomStoryActive());
            state = QuestState.fromNbt(QuestState.toNbt(state));
        }
    }

    @ParameterizedTest @ValueSource(strings = {"future_kingdom_arc", "living_kingdoms"})
    void formatTwoRetainsUnknownOrConflictingActiveArc(String arc) {
        var root = formatTwo("crowns_and_compacts", arc);
        var state = QuestState.fromNbt(root);
        assertFalse(state.storyLanesWritable());
        assertThrows(IllegalStateException.class, () -> state.restartPersonalProgress(owner));
        assertEquals(root.get("questManager"), QuestState.toNbt(state).get("questManager"));
    }

    @Test void legacyUnknownActiveArcIsNotSilentlyDropped() {
        var root = legacy(2);
        var manager = root.getCompoundOrEmpty("questManager");
        manager.getListOrEmpty("activeStoryArc").getCompoundOrEmpty(0).putString("v", "future_arc");
        var state = QuestState.fromNbt(root);
        assertFalse(state.storyLanesWritable());
        assertEquals(manager, QuestState.toNbt(state).getCompoundOrEmpty("questManager"));
    }

    private CompoundTag formatTwo(String... arcs) {
        var root = legacy(3);
        var manager = root.getCompoundOrEmpty("questManager");
        manager.putInt("storyLaneFormat", 2);
        manager.remove("activeStoryArc");
        var rows = new ListTag();
        for (String arc : arcs) {
            var row = ownerRow();
            row.putString("arc", arc);
            rows.add(row);
        }
        manager.put("storyActive", rows);
        return root;
    }

    @Test void bothNewSlotsAndClassicReadySurviveReload() {
        var state = QuestState.fromNbt(new CompoundTag());
        var data = state.getPlayerData(owner);
        data.setActiveStoryArc(StoryLane.CORE, StoryArcType.NIGHT_BELLS);
        data.setActiveStoryArc(StoryLane.KINGDOM, StoryArcType.LIVING_KINGDOMS);
        data.setStoryFlag("story_ready_night_bells_2", true);
        data.setStoryChapterProgress("night_bells", 2);
        data.setStoryChapterProgress("living_kingdoms", 3);
        for (int i=0;i<2;i++) {
            state = QuestState.fromNbt(QuestState.toNbt(state));
            data = state.getPlayerData(owner);
            assertEquals(StoryArcType.NIGHT_BELLS, data.getActiveStoryArc());
            assertTrue(data.isKingdomStoryActive());
            assertTrue(data.hasStoryFlag("story_ready_night_bells_2"));
        }
    }

    @Test void legacyKingdomReadyIsTransferredEvenWhenCoreOccupiesOldSlot() {
        var root=legacy(2);
        var manager=root.getCompoundOrEmpty("questManager");
        manager.getListOrEmpty("activeStoryArc").getCompoundOrEmpty(0).putString("v","night_bells");
        var state=QuestState.fromNbt(root); var data=state.getPlayerData(owner);
        assertEquals(StoryArcType.NIGHT_BELLS,data.getActiveStoryArc());
        assertFalse(data.isKingdomStoryActive());
        assertTrue(data.hasTradeRouteFlag("kingdoms.story.ready.2"));
        assertFalse(data.hasStoryFlag("story_ready_living_kingdoms_2"));
    }

    @Test void completedAndMalformedKingdomAreNotReactivated() {
        for (boolean completed : new boolean[]{false,true}) {
            var root=legacy(0);
            var manager=root.getCompoundOrEmpty("questManager");
            var rows=new ListTag(); var row=new CompoundTag();
            row.putString("id",owner.toString()); row.putString("key","living_kingdoms");
            row.putInt("v",completed?5:91); rows.add(row); manager.put("storyChapterProgress",rows);
            if(completed) {
                var entries=new ListTag(); var entry=new CompoundTag();
                entry.putString("id",owner.toString()); entry.putString("key","living_kingdoms");
                entries.add(entry); manager.put("storyCompletedEntries",entries);
            }
            var state=QuestState.fromNbt(root);
            assertFalse(state.getPlayerData(owner).isKingdomStoryActive());
        }
    }

    @Test void newerFormatKeepsRawRecordsAndRefusesDestructiveReset() {
        var root=legacy(2); var manager=root.getCompoundOrEmpty("questManager");
        manager.putInt("storyLaneFormat",47);
        manager.putString("kingdomStoryActive","future opaque owner data");
        manager.putLong("storyFutureReceipt",876543210L);
        var state=QuestState.fromNbt(root);
        assertThrows(IllegalStateException.class,()->state.restartPersonalProgress(owner));
        assertThrows(IllegalStateException.class,state::resetAllProgress);
        assertThrows(IllegalStateException.class,()->state.replacePersonalProgress(owner,new PlayerQuestData()));
        var saved=QuestState.toNbt(state).getCompoundOrEmpty("questManager");
        for(String key:manager.keySet()) if(key.startsWith("story") || key.equals("activeStoryArc") || key.equals("kingdomStoryActive"))
            assertEquals(manager.get(key),saved.get(key),key);
        var twice=QuestState.toNbt(QuestState.fromNbt(QuestState.toNbt(state))).getCompoundOrEmpty("questManager");
        assertEquals(saved,twice);
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.CsvSource({"missing","wrong_type","bad_owner","duplicate","extra_field"})
    void malformedNewActiveListIsPreservedInsteadOfDroppingStoryOwners(String kind) {
        var root=legacy(0); var manager=root.getCompoundOrEmpty("questManager");
        manager.putInt("storyLaneFormat",1);
        var rows=new ListTag(); var row=new CompoundTag(); row.putString("id",owner.toString()); rows.add(row);
        switch(kind) {
            case "missing" -> manager.remove("kingdomStoryActive");
            case "wrong_type" -> manager.putString("kingdomStoryActive","unknown");
            case "bad_owner" -> { row.putString("id","broken"); manager.put("kingdomStoryActive",rows); }
            case "duplicate" -> { rows.add(row.copy()); manager.put("kingdomStoryActive",rows); }
            default -> { row.putInt("future",2); manager.put("kingdomStoryActive",rows); }
        }
        var state=QuestState.fromNbt(root);
        assertThrows(IllegalStateException.class,()->state.restartPersonalProgress(owner));
        assertEquals(manager,QuestState.toNbt(state).getCompoundOrEmpty("questManager"));
    }
}
