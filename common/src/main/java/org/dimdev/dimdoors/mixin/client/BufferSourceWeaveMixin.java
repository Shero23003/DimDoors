package org.dimdev.dimdoors.mixin.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.dimdev.dimdoors.client.WeaveGlintRenderTypes;
import org.dimdev.dimdoors.client.WeaveRenderContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Map;

@Mixin(MultiBufferSource.BufferSource.class)
public abstract class BufferSourceWeaveMixin {
    @Shadow @Final protected Map<RenderType, BufferBuilder> fixedBuffers;

    @Inject(method = "endBatch(Lnet/minecraft/client/renderer/RenderType;)V", at = @At("RETURN"))
    private void dimdoors$flushWeaveGlint(RenderType vanilla, CallbackInfo ci) {
        WeaveGlintRenderTypes.endVanillaPass((MultiBufferSource.BufferSource) (Object) this, fixedBuffers, vanilla);
    }

    @ModifyVariable(method = "getBuffer", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private RenderType dimdoors$chooseWeaveGlint(RenderType vanilla) {
        int tier = WeaveRenderContext.current();
        if (tier == 0) return vanilla;
        RenderType selected = WeaveGlintRenderTypes.select(vanilla, tier);
        // Independently owned buffers from other mods may not have our fixed layers.
        // Keep vanilla rendering in this case instead of flushing the glint before its model.
        return fixedBuffers.containsKey(selected) ? selected : vanilla;
    }
}
