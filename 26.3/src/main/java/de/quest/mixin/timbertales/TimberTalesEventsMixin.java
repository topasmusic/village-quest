package de.quest.mixin.timbertales;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.quest.compat.TimberTalesFelling;
import de.quest.quest.special.LutteCoastalQuest;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.pichau.timbertales.TimberTalesEvents", remap = false)
abstract class TimberTalesEventsMixin {
    @Inject(method = "onBeforeBlockBreak", at = @At("HEAD"), cancellable = true, remap = false)
    private void villageQuest$allowManualSignalBreak(Level level, Player player, BlockPos pos, BlockState state,
                                                      BlockEntity blockEntity, CallbackInfoReturnable<Boolean> cir) {
        if (level instanceof ServerLevel world && state.is(BlockTags.LOGS)
                && LutteCoastalQuest.hasBuiltSignalBase(world, pos)) {
            cir.setReturnValue(true);
        }
    }

    @WrapOperation(method = "onBeforeBlockBreak", remap = false, require = 3, allow = 3,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lcom/pichau/timbertales/TimberTalesEvents;dropCutVisualItem("
                            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/item/ItemStack;)V"))
    private void villageQuest$rememberSingleCut(ServerLevel world, BlockPos pos, BlockState visual,
                                                 BlockState originalState, ItemStack tool, Operation<Void> original,
                                                 Level level, Player player) {
        original.call(world, pos, visual, originalState, tool);
        if (player instanceof ServerPlayer cutter && originalState.is(BlockTags.LOGS)) {
            TimberTalesFelling.rememberSingleCut(world, cutter, pos, visual, originalState);
        }
    }

    @WrapOperation(method = "onBeforeBlockBreak", remap = false,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lcom/pichau/timbertales/tree/FallingTreeManager;startOrQueue("
                            + "Lnet/minecraft/server/level/ServerLevel;Lcom/pichau/timbertales/tree/TreeScan;"
                            + "Lnet/minecraft/core/Direction;Ljava/util/Map;)V"))
    private void villageQuest$withCutter(@Coerce Object manager, ServerLevel world, @Coerce Object tree,
                                         Direction direction, Map<BlockPos, BlockState> originalStates,
                                         Operation<Void> original, Level level, Player player) {
        TimberTalesFelling.withPlayer(world, player, originalStates,
                () -> original.call(manager, world, tree, direction, originalStates));
    }
}
