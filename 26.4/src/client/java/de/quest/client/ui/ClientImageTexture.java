package de.quest.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** Client-thread pixel buffer with a reusable texture registered for menu rendering. */
public final class ClientImageTexture implements AutoCloseable {
    private final Identifier id;
    private final TextureManager textures;
    private final NativeImage pixels;
    private TextureResources resources;

    public ClientImageTexture(Identifier id, int width, int height) {
        this.id = id;
        this.textures = Minecraft.getInstance().getTextureManager();
        this.pixels = new NativeImage(width, height, false);
    }

    public NativeImage getPixels() {
        return pixels;
    }

    public void upload() {
        if (resources == null) {
            var next = TextureResources.from2dImage(id::toString, pixels);
            try {
                textures.registerProvider(id, new ExternalTextureProvider(next));
            } catch (RuntimeException exception) {
                next.close();
                throw exception;
            }
            resources = next;
            return;
        }
        pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.texture());
    }

    @Override
    public void close() {
        if (resources != null) {
            textures.release(id);
            resources.close();
            resources = null;
        }
        pixels.close();
    }
}
