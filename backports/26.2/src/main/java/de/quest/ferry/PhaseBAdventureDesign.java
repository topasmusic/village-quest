package de.quest.ferry;

import de.quest.ferry.FerryExpeditions.Stop;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

final class PhaseBAdventureDesign {
    private PhaseBAdventureDesign() {}

    enum Journey {
        KINGDOM(Stop.FORGE, Stop.CASTLE, Stop.CRYPT),
        WATCH(Stop.WATCHTOWER), CARGO(Stop.CARGO), MASTER(Stop.MASTERWORK);

        final List<Stop> stops;
        Journey(Stop... stops) { this.stops = List.of(stops); }
        String id() { return name().toLowerCase(Locale.ROOT); }
    }

    record Anchor(BlockPos position, Direction face, String block, int symbol) {
        Anchor(int x, int y, int z, Direction face, String block, int symbol) {
            this(new BlockPos(x,y,z), face, block, symbol);
        }
    }

    record Puzzle(List<Anchor> anchors, List<String> pieces, List<Integer> solution, Anchor treasure, BlockPos entry) {
        int allNotes() { return (1 << anchors.size()) - 1; }

        boolean solves(int notes, List<Integer> draft) {
            return (notes & allNotes()) == allNotes() && solution.equals(draft);
        }
    }

    private static final Direction E = Direction.EAST, W = Direction.WEST, N = Direction.NORTH, S = Direction.SOUTH;

    static Puzzle puzzle(Stop stop,FerryExpeditions.Layout layout) {
        if (stop!=Stop.FORGE || layout.structureRevision()!=FerryExpeditions.Layout.COMPACT_FORGE_REVISION) return puzzle(stop);
        var original=puzzle(stop);
        return new Puzzle(List.of(new Anchor(7,3,10,E,"anvil",2),
                new Anchor(4,4,14,E,"chiseled_stone_bricks",4),
                new Anchor(17,3,13,W,"crafting_table",6)),
                original.pieces(),original.solution(),null,new BlockPos(12,3,1));
    }

    static Puzzle puzzle(Stop stop) {
        return switch (stop) {
            case FORGE -> new Puzzle(List.of(new Anchor(13,3,10,E,"anvil",2),
                    new Anchor(5,4,22,E,"chiseled_stone_bricks",4), new Anchor(28,3,20,W,"crafting_table",6)),
                    List.of("bronze", "stone", "iron"), List.of(2,0,1), null, new BlockPos(17,3,1));
            case CASTLE -> new Puzzle(List.of(new Anchor(15,25,14,S,"chiseled_stone_bricks",3),
                    new Anchor(30,10,30,N,"dark_oak_planks",5), new Anchor(12,22,38,S,"chiseled_stone_bricks",2),
                    new Anchor(36,16,22,S,"polished_deepslate",6)),
                    List.of("west", "village", "north", "keep"), List.of(2,3,0,1), null, new BlockPos(30,3,1));
            case CRYPT -> new Puzzle(List.of(new Anchor(11,3,18,E,"chiseled_tuff",8), new Anchor(29,3,22,W,"chiseled_tuff",9),
                    new Anchor(11,3,28,E,"chiseled_tuff",10), new Anchor(28,3,33,W,"chiseled_tuff",11)),
                    List.of("evacuation", "oath", "warning", "stores"), List.of(2,3,0,1),
                    new Anchor(20,3,38,N,"polished_deepslate",7), new BlockPos(20,12,1));
            case WATCHTOWER -> new Puzzle(List.of(new Anchor(7,4,9,E,"chiseled_stone_bricks",1),
                    new Anchor(11,11,10,W,"polished_andesite",3), new Anchor(10,24,13,N,"chiseled_stone_bricks",4)),
                    List.of("door", "landing", "sky"), List.of(0,1,2), null, new BlockPos(9,3,1));
            case CARGO -> new Puzzle(List.of(new Anchor(7,3,5,S,"chiseled_stone_bricks",5),
                    new Anchor(14,3,15,E,"polished_andesite",4)),
                    List.of("ferry", "shed", "road"), List.of(1),
                    new Anchor(21,4,18,N,"polished_deepslate",7), new BlockPos(14,3,1));
            case MASTERWORK -> new Puzzle(List.of(new Anchor(8,3,10,E,"anvil",2), new Anchor(5,4,14,E,"chiseled_stone_bricks",5),
                    new Anchor(18,3,12,W,"crafting_table",6)),
                    List.of("brace", "pin", "measure"), List.of(2,0,1), null, new BlockPos(12,3,1));
            default -> throw new IllegalArgumentException("The Ferry Road uses its original clues");
        };
    }

    static String id(Stop stop) { return stop.name().toLowerCase(Locale.ROOT); }
}
