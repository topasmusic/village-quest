package de.quest.mixin;

import de.quest.reward.RaphaelRecordDelivery;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(JukeboxPlayable.class)
abstract class RaphaelJukeboxInsertMixin {
    @Inject(method = "tryInsertIntoJukebox", at = @At("HEAD"), cancellable = true)
    private static void villageQuest$checkRecord(Level level, BlockPos pos, ItemStack stack, Player actor,
                                                 CallbackInfoReturnable<InteractionResult> callback) {
        if (level instanceof ServerLevel world && actor instanceof ServerPlayer player
                && !RaphaelRecordDelivery.mayPlay(world, stack)) {
            player.sendSystemMessage(Component.translatable("quest.village-quest.raphael.delivery.replaced"));
            callback.setReturnValue(InteractionResult.FAIL);
        }
    }
}
