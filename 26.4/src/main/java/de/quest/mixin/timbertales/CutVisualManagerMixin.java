package de.quest.mixin.timbertales;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.quest.compat.TimberTalesFelling;
import de.quest.quest.special.LutteCoastalQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.pichau.timbertales.cut.CutVisualManager", remap = false)
abstract class CutVisualManagerMixin {
    // Lutté's proof needs the placed log to remain a log, including when a cut item was placed.
    @Inject(method = {"show", "placeStored"}, at = @At("HEAD"), cancellable = true, remap = false, require = 2)
    private void villageQuest$preserveSignal(CallbackInfo ci, @Local(argsOnly = true) ServerLevel world,
                                             @Local(argsOnly = true) BlockPos pos) {
        if (LutteCoastalQuest.hasBuiltSignalBase(world, pos)) {
            ci.cancel();
        }
    }

    @WrapOperation(method = "show", remap = false,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lnet/minecraft/server/level/ServerLevel;setBlock("
                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean villageQuest$recordCut(ServerLevel world, BlockPos pos, BlockState replacement,
                                            int flags, Operation<Boolean> original) {
        boolean changed = original.call(world, pos, replacement, flags);
        if (changed) {
            TimberTalesFelling.recordTerrainChange(world, pos);
        }
        return changed;
    }
}
