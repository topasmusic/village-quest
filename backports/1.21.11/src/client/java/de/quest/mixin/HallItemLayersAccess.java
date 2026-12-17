package de.quest.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.class)
public interface HallItemLayersAccess {
    @Accessor("activeLayerCount") int vq$layerCount();
    @Accessor("displayContext") net.minecraft.world.item.ItemDisplayContext vq$displayContext();
    @Accessor("layers") ItemStackRenderState.LayerRenderState[] vq$layers();
}
