package de.quest.mixin;

import de.quest.client.render.HallRenderer;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Consume placement shortcuts before vanilla opens the pause screen or dispatches conflicting bindings. */
@Mixin(KeyboardHandler.class)
public abstract class HallPlacementKeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void villageQuest$placement(long window, int action, KeyEvent event, CallbackInfo callback) {
        var client = Minecraft.getInstance();
        if (window == client.getWindow().handle() && HallRenderer.placementKey(client, action, event)) callback.cancel();
    }
}
