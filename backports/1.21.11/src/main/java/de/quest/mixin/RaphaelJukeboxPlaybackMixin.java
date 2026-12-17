package de.quest.mixin;

import de.quest.reward.RaphaelRecordDelivery;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(JukeboxBlockEntity.class)
abstract class RaphaelJukeboxPlaybackMixin {
    @Inject(method = "canPlaceItem", at = @At("RETURN"), cancellable = true)
    private void villageQuest$checkAutomation(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        var box = (JukeboxBlockEntity) (Object) this;
        if (callback.getReturnValue() && box.getLevel() instanceof ServerLevel world
                && !RaphaelRecordDelivery.mayPlay(world, stack)) callback.setReturnValue(false);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private static void villageQuest$stopRetiredRecord(Level level, BlockPos pos, BlockState state,
                                                       JukeboxBlockEntity box, CallbackInfo callback) {
        if (level instanceof ServerLevel world && box.getSongPlayer().isPlaying()
                && !RaphaelRecordDelivery.mayPlay(world, box.getTheItem())) {
            box.getSongPlayer().stop(world, state);
            box.setChanged();
        }
    }
}
