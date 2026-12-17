package de.quest.mixin;

import de.quest.kingdom.QuestActionDialogs;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class QuestSystemChatMixin {
    @Unique private static final ThreadLocal<Boolean> VQ_DIALOG_MESSAGE = ThreadLocal.withInitial(() -> false);

    @Inject(method="sendSystemMessage(Lnet/minecraft/network/chat/Component;Z)V",at=@At("HEAD"),cancellable=true)
    private void vq$openActionDialog(Component message,boolean overlay,CallbackInfo callback) {
        if (VQ_DIALOG_MESSAGE.get()) return;
        var player=(ServerPlayer)(Object)this;
        var clean=QuestActionDialogs.moveFromChat(player,message,overlay);
        if (!overlay) clean=de.quest.kingdom.QuestMessageStyle.present(player,clean);
        if (clean==message) return;
        VQ_DIALOG_MESSAGE.set(true);
        try { if (clean!=null && !clean.getString().isBlank()) player.sendSystemMessage(clean,false); }
        finally { VQ_DIALOG_MESSAGE.remove(); }
        callback.cancel();
    }
}
