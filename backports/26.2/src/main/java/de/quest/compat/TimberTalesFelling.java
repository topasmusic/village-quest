package de.quest.compat;

import com.google.common.collect.MapMaker;
import de.quest.config.VillageQuestServerConfig;
import de.quest.data.QuestState;
import de.quest.quest.daily.DailyQuestService;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

public final class TimberTalesFelling {
    private static final ThreadLocal<Felling> CURRENT_CUT = new ThreadLocal<>();
    // Timber Tales may start the tree in a later tick. Key by the queued object's identity.
    private static final Map<Object, Felling> QUEUED = new MapMaker().weakKeys().makeMap();
    private static final Map<ServerPlayer, SingleCut> SINGLE_CUTS = new MapMaker().weakKeys().makeMap();
    private static final Map<Entity, Cutter> IMPACT_SOURCES = new MapMaker().weakKeys().makeMap();

    private TimberTalesFelling() {}

    public static void withPlayer(ServerLevel world, Player player, Map<BlockPos, BlockState> originalStates,
                                  Runnable queueTree) {
        Felling previous = CURRENT_CUT.get();
        Felling felling = null;
        if (player instanceof ServerPlayer cutter && !cutter.isSpectator()) {
            IntConsumer progress = DailyQuestService.captureWoodcuttingProgress(world, cutter);
            felling = new Felling(new Cutter(cutter.getUUID(), cutter.isCreative()),
                    progress, progress == null ? Map.of() : Map.copyOf(originalStates));
        }
        CURRENT_CUT.set(felling);
        try {
            queueTree.run();
        } finally {
            if (previous == null) {
                CURRENT_CUT.remove();
            } else {
                CURRENT_CUT.set(previous);
            }
        }
    }

    public static void remember(Object queuedTree) {
        Felling felling = CURRENT_CUT.get();
        if (felling != null) {
            QUEUED.put(queuedTree, felling);
        }
    }

    public static void recordTerrainChange(ServerLevel world, BlockPos pos) {
        QuestState.get(world.getServer()).markTerrainModified(world, pos);
    }

    public static void removed(ServerLevel world, Object queuedTree, BlockPos pos, BlockState previousState) {
        recordTerrainChange(world, pos);
        Felling felling = QUEUED.get(queuedTree);
        if (felling != null && felling.progress != null
                && felling.originalStates.getOrDefault(pos, previousState).is(BlockTags.LOGS)) {
            felling.logs++;
        }
    }

    public static void finish(Object queuedTree) {
        Felling felling = QUEUED.remove(queuedTree);
        if (felling != null && felling.logs > 0) {
            felling.progress.accept(felling.logs);
        }
    }

    public static void rememberImpactSource(Object queuedTree, Entity display) {
        Felling felling = QUEUED.get(queuedTree);
        if (felling != null) {
            IMPACT_SOURCES.put(display, felling.cutter);
        }
    }

    public static UUID impactCutter(Entity display) {
        if (display == null) return null;
        Cutter cutter = IMPACT_SOURCES.get(display);
        if (cutter == null || cutter.creative && !VillageQuestServerConfig.get().socialReputation().trackCreative()) {
            return null;
        }
        return cutter.id;
    }

    public static void rememberSingleCut(ServerLevel world, ServerPlayer cutter, BlockPos pos,
                                         BlockState visualState, BlockState originalState) {
        SINGLE_CUTS.put(cutter, new SingleCut(world, pos.immutable(), visualState, originalState));
    }

    public static BlockState finishSingleCut(ServerLevel world, ServerPlayer cutter, BlockPos pos, BlockState state) {
        SingleCut cut = SINGLE_CUTS.remove(cutter);
        if (cut != null && cut.world == world && cut.pos.equals(pos) && cut.visualState == state) {
            return cut.originalState;
        }
        return state;
    }

    public static void cancelSingleCut(ServerPlayer cutter) {
        SINGLE_CUTS.remove(cutter);
    }

    private record SingleCut(ServerLevel world, BlockPos pos, BlockState visualState, BlockState originalState) {}
    private record Cutter(UUID id, boolean creative) {}

    private static final class Felling {
        private final Cutter cutter;
        private final IntConsumer progress;
        private final Map<BlockPos, BlockState> originalStates;
        private int logs;

        private Felling(Cutter cutter, IntConsumer progress, Map<BlockPos, BlockState> originalStates) {
            this.cutter = cutter;
            this.progress = progress;
            this.originalStates = originalStates;
        }
    }
}
