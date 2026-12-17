package de.quest.mixin.timbertales;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.quest.compat.TimberTalesFelling;
import de.quest.quest.special.LutteCoastalQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.pichau.timbertales.tree.FallingTreeManager", remap = false)
abstract class FallingTreeManagerMixin {
    @Inject(method = "enqueuePrepared", at = @At("HEAD"), remap = false)
    private void villageQuest$rememberCutter(ServerLevel world, @Coerce Object queuedTree,
                                             java.util.List<?> activeTrees, CallbackInfo ci) {
        TimberTalesFelling.remember(queuedTree);
    }

    // Both planned tree blocks and leftover leaves are real terrain changes.
    @WrapOperation(method = "start", remap = false, require = 2, allow = 2,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lnet/minecraft/server/level/ServerLevel;setBlock("
                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private static boolean villageQuest$countRemoval(ServerLevel world, BlockPos pos, BlockState replacement,
                                                     int flags, Operation<Boolean> original, ServerLevel level,
                                                     @Coerce Object queuedTree,
                                                     @Local(index = 8) BlockState previousState) {
        if (LutteCoastalQuest.hasBuiltSignalBase(world, pos)) {
            return false;
        }
        boolean removed = original.call(world, pos, replacement, flags);
        if (removed) {
            TimberTalesFelling.removed(world, queuedTree, pos, previousState);
        }
        return removed;
    }

    // The display has been created and its original block was successfully removed.
    @Inject(method = "start", remap = false,
            at = @At(value = "INVOKE", remap = false, target = "Ljava/util/Set;add(Ljava/lang/Object;)Z"))
    private static void villageQuest$attributeImpact(ServerLevel world, @Coerce Object queuedTree,
                                                       java.util.List<?> activeTrees, @Coerce Object woodChips,
                                                       CallbackInfo ci, @Local(index = 9) Display.BlockDisplay display) {
        TimberTalesFelling.rememberImpactSource(queuedTree, display);
    }

    @Inject(method = "start", at = @At("RETURN"), remap = false)
    private static void villageQuest$finishFelling(ServerLevel world, @Coerce Object queuedTree,
                                                    java.util.List<?> activeTrees, @Coerce Object woodChips,
                                                    CallbackInfo ci) {
        TimberTalesFelling.finish(queuedTree);
    }
}
