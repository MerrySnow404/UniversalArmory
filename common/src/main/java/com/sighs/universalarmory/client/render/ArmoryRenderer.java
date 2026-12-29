package com.sighs.universalarmory.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sighs.universalarmory.block.ArmoryBlock;
import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import com.sighs.universalarmory.gui.HolographicArmory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

public final class ArmoryRenderer implements BlockEntityRenderer<ArmoryBlockEntity> {
    private final BlockRenderDispatcher blocks;

    public ArmoryRenderer(BlockEntityRendererProvider.Context context) {
        blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(ArmoryBlockEntity entity, float partialTick, PoseStack poses, MultiBufferSource buffers,
                       int light, int overlay) {
        if (entity.wall != null && entity.wall.origin().equals(entity.getBlockPos())) {
            com.sighs.universalarmory.client.wall.Blueprint.render(entity, poses, buffers, partialTick);
            return;
        }
        var state = entity.getBlockState();
        if (!(state.getBlock() instanceof ArmoryBlock block)) return;
        if (block.isCreative()) {
            blocks.getModelRenderer().renderModel(poses.last(), buffers.getBuffer(RenderType.glintDirect()),
                    state, blocks.getBlockModel(state), 1, 1, 1, light, overlay);
        }
        var panel = HolographicArmory.projectionFor(entity);
        if (panel == null) return;
        double halfHeight = panel.getHeight() * panel.getScale() / 2;
        double halfWidth = panel.getWidth() * panel.getScale() / 2;
        Vec3 lens = new Vec3(.5, .60, .5);
        Vec3 center = new Vec3(.5, HolographicArmory.PANEL_BOTTOM + halfHeight, .5);
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 normal = eye.subtract(Vec3.atLowerCornerOf(entity.getBlockPos())).subtract(center).normalize();
        Vec3 right = new Vec3(normal.z, 0, -normal.x).normalize();
        Vec3 edge = center.subtract(normal.cross(right).scale(halfHeight));
        var beam = buffers.getBuffer(RenderType.lightning());
        Matrix4f pose = poses.last().pose();
        float time = (entity.getLevel().getGameTime() % 60 + partialTick) / 60f;
        for (int i = -6; i < 6; i++) {
            double start = i / 6.0, end = (i + 1) / 6.0;
            int pulse = (int) (35 + 15 * Math.cos((time + start) * Math.PI * 2));
            ray(beam, pose, lens.add(right.scale(start * .16)), block.isCreative(), 140);
            ray(beam, pose, lens.add(right.scale(end * .16)), block.isCreative(), 140);
            ray(beam, pose, edge.add(right.scale(end * halfWidth)), block.isCreative(), pulse);
            ray(beam, pose, edge.add(right.scale(start * halfWidth)), block.isCreative(), pulse / 3);
        }
    }

    private static void ray(VertexConsumer out, Matrix4f matrix, Vec3 point, boolean creative, int alpha) {
        out.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                .color(creative ? 196 : 32, creative ? 86 : 230, 255, alpha).endVertex();
    }
}
