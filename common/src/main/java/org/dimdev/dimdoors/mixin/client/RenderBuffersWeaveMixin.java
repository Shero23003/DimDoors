package org.dimdev.dimdoors.mixin.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderType;
import org.dimdev.dimdoors.client.WeaveGlintRenderTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.Map;

@Mixin(RenderBuffers.class)
public abstract class RenderBuffersWeaveMixin {
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/MultiBufferSource;immediateWithBuffers(Ljava/util/Map;Lcom/mojang/blaze3d/vertex/BufferBuilder;)Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"), index = 0)
    private Map<RenderType, BufferBuilder> dimdoors$addWeaveBuffers(Map<RenderType, BufferBuilder> buffers) {
        WeaveGlintRenderTypes.addBuffers(buffers);
        return buffers;
    }
}
