package de.quest.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import java.util.List;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface HallItemQuadsAccess {
    @Accessor("quads") List<BakedQuad> vq$quads();
    @Invoker("applyTransform") void vq$apply(PoseStack.Pose pose);
}
