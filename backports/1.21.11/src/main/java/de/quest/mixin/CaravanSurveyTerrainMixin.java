package de.quest.mixin;

import de.quest.caravan.TradeRouteService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Discards survey observations on native block-state edits, including direct chunk writes. */
@Mixin(LevelChunk.class)
abstract class CaravanSurveyTerrainMixin {
    @Inject(method = "setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("RETURN"))
    private void villageQuest$invalidateSurveyTerrain(BlockPos pos, BlockState state, int flags,
                                                      CallbackInfoReturnable<BlockState> callback) {
        BlockState before = callback.getReturnValue();
        if (before != null && before != state && ((LevelChunk) (Object) this).getLevel() instanceof ServerLevel world) {
            TradeRouteService.onSurveyBlockChanged(world, pos);
        }
    }
}
