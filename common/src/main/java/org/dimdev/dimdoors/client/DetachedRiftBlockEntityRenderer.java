package org.dimdev.dimdoors.client;

import com.flowpowered.math.TrigMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.architectury.utils.GameInstance;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Random;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.util.RGBA;
import org.dimdev.dimdoors.block.entity.DetachedRiftBlockEntity;
import org.dimdev.dimdoors.block.entity.RiftBlockEntity;
import org.dimdev.dimdoors.client.tesseract.Tesseract;
import org.dimdev.dimdoors.item.ModItems;
import org.dimdev.dimdoors.rift.targets.IdMarker;

@Environment(EnvType.CLIENT)
public class DetachedRiftBlockEntityRenderer implements BlockEntityRenderer<DetachedRiftBlockEntity> {
    public static final ResourceLocation TESSERACT_PATH = DimensionalDoors.id("textures/other/tesseract.png");
    private static final RGBA DEFAULT_COLOR = new RGBA(1, 1, 1, 1);

    private static final Tesseract TESSERACT = new Tesseract();
    private static final RiftCurves.PolygonInfo CURVE = RiftCurves.CURVES.get(1);

    @Override
    public void render(DetachedRiftBlockEntity rift, float tickDelta, PoseStack matrices, MultiBufferSource vcs, int breakProgress, int alpha) {
		if(GameInstance.getClient().player != null && GameInstance.getClient().player.getItemInHand(InteractionHand.MAIN_HAND).is(ModItems.RIFT_CONFIGURATION_TOOL.get()) && rift.getData().getDestination() instanceof IdMarker idMarker) {
			matrices.pushPose();
			matrices.translate(0.5, 0.5, 0.5);

            GameInstance.getClient().font.drawInBatch(Component.literal(String.valueOf(idMarker.getId())), 0f,0f, 0xffffffff, false, matrices.last().pose(), vcs, Font.DisplayMode.NORMAL, 0x000000, LightTexture.FULL_BRIGHT);

			matrices.popPose();
		}

    	if (DimensionalDoors.getConfig().getGraphicsConfig().showRiftCore || RiftBlockEntity.showRiftCoreUntil - System.currentTimeMillis() >= 0)
            this.renderTesseract(vcs.getBuffer(DimensionalDoorsClient.detector.shaderPackOn() ? RenderType.entityCutoutNoCull(TESSERACT_PATH) : MyRenderLayer.TESSERACT), rift, matrices, tickDelta);
        this.renderCrack(vcs.getBuffer(MyRenderLayer.CRACK), matrices, rift);
        if (rift.hasPendingMerge() && rift.isMergeLeader())
            renderMergeArcs(matrices.last().pose(), vcs.getBuffer(MyRenderLayer.CRACK), rift);
    }

    @Override
    public boolean shouldRenderOffScreen(DetachedRiftBlockEntity rift) {
        return rift.hasPendingMerge() && rift.isMergeLeader();
    }

    /** Render two flickering white, jagged arcs, without moving either rift. */
    private static void renderMergeArcs(Matrix4f matrix, VertexConsumer vc, DetachedRiftBlockEntity rift) {
        var source = rift.getBlockPos();
        var partner = rift.getMergePartner();
        Vec3 start = new Vec3(.5, 1.5, .5);
        Vec3 delta = new Vec3(partner.getX() - source.getX(), partner.getY() - source.getY(), partner.getZ() - source.getZ());
        if (delta.lengthSqr() < 0.01) return;
        Vec3 direction = delta.normalize();
        Vec3 side = direction.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 0.001) side = direction.cross(new Vec3(1, 0, 0));
        side = side.normalize();
        Vec3 up = direction.cross(side).normalize();
        int steps = Math.max(5, Math.min(32, (int)Math.ceil(delta.length() * 2)));
        long time = rift.getLevel() == null ? 0 : rift.getLevel().getGameTime();
        Random random = new Random(source.asLong() ^ rift.getMergeFinishTick() ^ (time * 31));
        for (int arc = 0; arc < 2; arc++) {
            Vec3 previous = start;
            for (int i = 1; i <= steps; i++) {
                double t = (double)i / steps;
                double jitter = i == steps ? 0 : .35 * Math.sin(t * Math.PI);
                Vec3 point = start.add(delta.scale(t))
                        .add(side.scale((random.nextDouble() - .5) * jitter))
                        .add(up.scale((random.nextDouble() - .5) * jitter));
                double width = arc == 0 ? .035 : .018;
                ribbon(matrix, vc, previous, point, side.scale(width));
                ribbon(matrix, vc, previous, point, up.scale(width));
                previous = point;
            }
        }
    }

    private static void ribbon(Matrix4f matrix, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 offset) {
        Vec3 a1 = a.add(offset), a2 = a.subtract(offset), b1 = b.add(offset), b2 = b.subtract(offset);
        whiteVertex(matrix, vc, a1); whiteVertex(matrix, vc, a2); whiteVertex(matrix, vc, b1);
        whiteVertex(matrix, vc, b1); whiteVertex(matrix, vc, a2); whiteVertex(matrix, vc, b2);
    }

    private static void whiteVertex(Matrix4f matrix, VertexConsumer vc, Vec3 point) {
        vc.vertex(matrix, (float)point.x, (float)point.y, (float)point.z)
                .color(1f, 1f, 1f, 1f).endVertex();
    }

    private void renderCrack(VertexConsumer vc, PoseStack matrices, DetachedRiftBlockEntity rift) {
        matrices.pushPose();
        matrices.translate(0.5, 1.5, 0.5);
        RiftCrackRenderer.drawCrack(matrices.last().pose(), vc, 0, RiftCurves.CURVES.get(rift.getCurveID()), DimensionalDoors.getConfig().getGraphicsConfig().riftSize * rift.size / 150, 0);//0xF1234568L * rift.hashCode());
        matrices.popPose();
    }

    private void renderTesseract(VertexConsumer vc, DetachedRiftBlockEntity rift, PoseStack matrices, float tickDelta) {
        double radian = this.nextAngle(rift, tickDelta) * TrigMath.DEG_TO_RAD;
        RGBA color = DEFAULT_COLOR;

        matrices.pushPose();

        matrices.translate(0.5, 0.5, 0.5);
        matrices.scale(0.25f, 0.25f, 0.25f);

        TESSERACT.draw(matrices.last().pose(), vc, color, radian);

        matrices.popPose();
    }

    private double nextAngle(DetachedRiftBlockEntity rift, float tickDelta) {
        rift.renderAngle = (rift.renderAngle + 5 * tickDelta) % 360;
        return rift.renderAngle;
    }
}
