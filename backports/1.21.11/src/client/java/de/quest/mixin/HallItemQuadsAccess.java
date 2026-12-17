package de.quest.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface HallItemQuadsAccess {
    @Accessor("quads") List<BakedQuad> vq$quads();
    @Accessor("transform") ItemTransform vq$transform();
}
