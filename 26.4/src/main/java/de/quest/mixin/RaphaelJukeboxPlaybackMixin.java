package de.quest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.quest.reward.RaphaelRecordDelivery;
import java.util.OptionalInt;
import net.minecraft.core.Holder;
import net.minecraft.world.Container;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.level.LevelAccessor;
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

    @Inject(method = "tickWithRecord", at = @At("HEAD"), cancellable = true)
    private static void villageQuest$stopRetiredRecord(Level level, BlockPos pos, BlockState state,
                                                       JukeboxBlockEntity box, CallbackInfo callback) {
        if (level instanceof ServerLevel world && box.getSongPlayer().isPlaying()
                && !RaphaelRecordDelivery.mayPlay(world, box.getTheItem())) {
            box.getSongPlayer().stop(world, state);
            box.setChanged();
            callback.cancel();
        }
    }

    @WrapOperation(method = {"setTheItem", "lambda$tryForcePlaySong$0"}, require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/JukeboxSongPlayer;play(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/Holder;)V"))
    private void villageQuest$playOnlyCurrentRecord(JukeboxSongPlayer player, LevelAccessor level,
                                                     Holder<JukeboxSong> song, Operation<Void> original) {
        var box = (JukeboxBlockEntity) (Object) this;
        if (!(level instanceof ServerLevel world) || RaphaelRecordDelivery.mayPlay(world, box.getTheItem())) {
            original.call(player, level, song);
        }
    }

    @WrapOperation(method = "tryToAdvancePlaylist", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/JukeboxBlockEntity;findNextPlaylistPosition(Lnet/minecraft/world/Container;I)Ljava/util/OptionalInt;"))
    private OptionalInt villageQuest$skipRetiredPlaylistRecords(Container items, int previous,
                                                                 Operation<OptionalInt> original) {
        var box = (JukeboxBlockEntity) (Object) this;
        OptionalInt next = original.call(items, previous);
        if (!(box.getLevel() instanceof ServerLevel world) || next.isEmpty()) return next;
        int first = next.getAsInt();
        do {
            if (RaphaelRecordDelivery.mayPlay(world, items.getItem(next.getAsInt()))) return next;
            next = original.call(items, next.getAsInt());
        } while (next.isPresent() && next.getAsInt() != first);
        return OptionalInt.empty();
    }
}
