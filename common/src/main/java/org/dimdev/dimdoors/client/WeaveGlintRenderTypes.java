package org.dimdev.dimdoors.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import org.dimdev.dimdoors.DimensionalDoors;

import java.util.LinkedHashMap;
import java.util.Map;

/** Glint overlays reuse the animation and texture of the corresponding vanilla pass. */
@Environment(EnvType.CLIENT)
public abstract class WeaveGlintRenderTypes extends RenderType {
    private record Pair(RenderType black, RenderType white) {}
    private static final Map<RenderType, Pair> GLINTS = new LinkedHashMap<>();

    static {
        register(RenderType.armorGlint(), "armor", true, false, false);
        register(RenderType.armorEntityGlint(), "armor_entity", true, true, false);
        register(RenderType.glintTranslucent(), "translucent", false, false, true);
        register(RenderType.glint(), "item", false, false, false);
        register(RenderType.glintDirect(), "item_direct", false, false, false);
        register(RenderType.entityGlint(), "entity", false, true, true);
        register(RenderType.entityGlintDirect(), "entity_direct", false, true, false);
    }

    private WeaveGlintRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                                  boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    private static void register(RenderType vanilla, String name, boolean armor, boolean entity,
                                 boolean itemEntityTarget) {
        GLINTS.put(vanilla, new Pair(
                createWeave("dimdoors_black_" + name, false, armor, entity, itemEntityTarget),
                createWeave("dimdoors_white_" + name, true, armor, entity, itemEntityTarget)));
    }

    private static RenderType createWeave(String name, boolean white, boolean armor, boolean entity,
                                          boolean itemEntityTarget) {
        var state = CompositeState.builder()
                .setShaderState(new ShaderStateShard(white ? ModShaders::getRealityWeaveGlint : ModShaders::getWorldThreadGlint))
                .setTextureState(new TextureStateShard(entity ? ItemRenderer.ENCHANTED_GLINT_ENTITY
                        : ItemRenderer.ENCHANTED_GLINT_ITEM, true, false))
                // Source-alpha blending makes black a darkening overlay rather than invisible additive light.
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .setDepthTestState(EQUAL_DEPTH_TEST)
                .setTexturingState(entity ? ENTITY_GLINT_TEXTURING : GLINT_TEXTURING)
                .setLayeringState(armor ? VIEW_OFFSET_Z_LAYERING : NO_LAYERING)
                .setOutputState(itemEntityTarget ? ITEM_ENTITY_TARGET : MAIN_TARGET);
        return RenderType.create(name, DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS,
                256, false, false, state.createCompositeState(false));
    }

    /** Fixed buffers flush after the underlying model, so EQUAL depth works for both glint colors. */
    public static void addBuffers(Map<RenderType, BufferBuilder> buffers) {
        for (Pair pair : GLINTS.values()) {
            buffers.computeIfAbsent(pair.black(), type -> new BufferBuilder(type.bufferSize()));
            buffers.computeIfAbsent(pair.white(), type -> new BufferBuilder(type.bufferSize()));
        }
    }

    /** Mirror explicit vanilla glint flushes (including fabulous graphics' render targets). */
    public static void endVanillaPass(net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,
                                      Map<RenderType, BufferBuilder> fixed, RenderType vanilla) {
        Pair pair = GLINTS.get(vanilla);
        if (pair == null) return;
        if (fixed.containsKey(pair.black())) buffers.endBatch(pair.black());
        if (fixed.containsKey(pair.white())) buffers.endBatch(pair.white());
    }

    public static RenderType select(RenderType vanilla, int tier) {
        if (tier == 0) return vanilla;
        Pair pair = GLINTS.get(vanilla);
        if (pair == null || !DimensionalDoors.getConfig().getGraphicsConfig().customWeaveGlint) return vanilla;
        // Resource reloads or an unavailable shader gracefully retain the ordinary glint.
        if (tier >= 2) return ModShaders.getRealityWeaveGlint() == null ? vanilla : pair.white();
        return ModShaders.getWorldThreadGlint() == null ? vanilla : pair.black();
    }
}
