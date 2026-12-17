package de.quest.ferry;

import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import de.quest.ferry.FerryExpeditions.Stop;
import de.quest.ferry.PhaseBAdventureDesign.Journey;
import java.util.List;

final class PhaseBProgress {
    private static final String DATA = "phase_b.adventure.";
    private static final String EARNED = PersonalResetReceipts.PREFIX + DATA;
    private final PlayerQuestData data;
    private final Journey journey;
    private final String key;

    PhaseBProgress(PlayerQuestData data, Journey journey) {
        this.data = data;
        this.journey = journey;
        key = DATA + journey.id() + ".";
    }

    Journey journey() { return journey; }

    Long route() {
        try { return Long.valueOf(data.getTradeRouteString(key + "route")); }
        catch (NumberFormatException invalid) { return null; }
    }

    Long checkpointRoute() {
        try { return Long.valueOf(data.getTradeRouteString(key + "checkpoint")); }
        catch (NumberFormatException invalid) { return null; }
    }

    boolean canAbandon() {
        return route() != null && !completed() && data.storyLanesWritable();
    }

    boolean abandon() {
        if (!canAbandon()) return false;
        var current = stop();
        data.setTradeRouteString(key + "checkpoint", step() == 0 ? "" : Long.toString(route()));
        data.setTradeRouteString(key + "route", "");
        data.setTradeRouteInt(key + "notes",0);
        data.setTradeRouteFlag(key + "retry",false);
        if (current != null) data.setTradeRouteFlag(key + "solved." + step(),false);
        return true;
    }

    int step() { return data.getTradeRouteInt(key + "step"); }
    int notes() { return data.getTradeRouteInt(key + "notes"); }
    Stop stop() { return route() != null && step() >= 0 && step() < journey.stops.size() ? journey.stops.get(step()) : null; }
    boolean solved() { return stop() != null && data.hasTradeRouteFlag(key + "solved." + step()); }
    boolean foundTreasure() { return data.hasTradeRouteFlag(EARNED + journey.id() + ".treasure"); }
    boolean completed() { return data.hasTradeRouteFlag(EARNED + journey.id() + ".complete"); }
    String ruling() { return data.getTradeRouteString(EARNED + journey.id() + ".ruling"); }
    String base() { return key; }

    boolean start(long route) {
        if (route() != null || completed() || !data.storyLanesWritable()) return false;
        var checkpoint = checkpointRoute();
        data.setTradeRouteString(key + "route", Long.toString(checkpoint == null ? route : checkpoint));
        data.setTradeRouteString(key + "checkpoint", "");
        return true;
    }

    boolean found(int index) { return (notes() & 1 << index) != 0; }
    boolean needsRecheck() { return data.hasTradeRouteFlag(key + "retry"); }
    boolean needsClue(int index) { return !found(index) || needsRecheck() && index == 0; }

    boolean observe(int index) {
        var stop = stop();
        if (stop == null || solved() || index < 0 || index >= PhaseBAdventureDesign.puzzle(stop).anchors().size()
                || !needsClue(index) || !data.storyLanesWritable()) return false;
        if (index == 0 && needsRecheck()) data.setTradeRouteFlag(key + "retry", false);
        data.setTradeRouteInt(key + "notes", notes() | 1 << index);
        return true;
    }

    boolean answer(List<Integer> draft) {
        var stop = stop();
        if (stop == null || solved() || needsRecheck() || !data.storyLanesWritable()) return false;
        var puzzle = PhaseBAdventureDesign.puzzle(stop);
        if ((notes() & puzzle.allNotes()) != puzzle.allNotes() || draft.size() != puzzle.solution().size()
                || draft.stream().anyMatch(index -> index < 0 || index >= puzzle.pieces().size())) return false;
        if (!puzzle.solves(notes(), draft)) {
            data.setTradeRouteFlag(key + "retry", true);
            return false;
        }
        data.setTradeRouteFlag(key + "solved." + step(), true);
        if (puzzle.treasure() == null) advance();
        return true;
    }

    boolean treasure() {
        var stop = stop();
        if (stop == null || !solved() || PhaseBAdventureDesign.puzzle(stop).treasure() == null
                || foundTreasure() || !data.storyLanesWritable()) return false;
        data.setTradeRouteFlag(EARNED + journey.id() + ".treasure", true);
        advance();
        return true;
    }

    private void advance() {
        data.setTradeRouteInt(key + "step", step()+1);
        data.setTradeRouteInt(key + "notes",0);
        if (journey != Journey.KINGDOM && step() == journey.stops.size())
            data.setTradeRouteFlag(EARNED + journey.id() + ".complete", true);
    }

    boolean decide(String ruling) {
        if (journey != Journey.KINGDOM || !foundTreasure() || completed() || !data.storyLanesWritable()
                || !List.of("remembrance","vigilance","renewal").contains(ruling)) return false;
        data.setTradeRouteString(EARNED + journey.id() + ".ruling", ruling);
        data.setTradeRouteFlag(EARNED + journey.id() + ".complete", true);
        return true;
    }

    static String rebuildKey() { return EARNED + "kingdom.rebuilt"; }
}
