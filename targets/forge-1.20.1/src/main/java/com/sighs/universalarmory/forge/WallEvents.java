package com.sighs.universalarmory.forge;

import com.sighs.universalarmory.Universalarmory;
import com.sighs.universalarmory.wall.Wall;
import com.sighs.universalarmory.wall.WallItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Universalarmory.MODID, value = Dist.CLIENT)
public final class WallEvents {
    private static Wall.Plan preview;

    @SubscribeEvent public static void fov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        if (Minecraft.getInstance().screen instanceof com.sighs.universalarmory.client.wall.WallView view)
            event.setFOV(net.minecraft.util.Mth.lerp(view.travel(), event.getFOV(), 60));
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof com.sighs.universalarmory.client.wall.WallView) event.setCanceled(true);
    }

    @SubscribeEvent public static void hideCell(net.minecraftforge.client.event.RenderHighlightEvent.Block event) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getBlockState(event.getTarget().getBlockPos()).getBlock() instanceof com.sighs.universalarmory.wall.WallBlock)
            event.setCanceled(true);
    }
    @SubscribeEvent public static void outline(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        preview = null;
        if (mc.player == null || mc.screen != null) return;
        var stack = mc.player.getMainHandItem();
        if (!(stack.getItem() instanceof WallItem)) stack = mc.player.getOffhandItem();
        if (!(stack.getItem() instanceof WallItem) || !(mc.player.pick(12, event.getPartialTick(), false) instanceof BlockHitResult hit)
                || hit.getType() == HitResult.Type.MISS) return;
        preview = Wall.plan(mc.player, stack, hit.getBlockPos(), hit.getDirection());
        Wall w = preview.wall();
        if (w.width() > 16 || w.height() > 16) return;
        Vec3 center = w.center().subtract(event.getCamera().getPosition());
        boolean z = w.face().getStepZ() != 0;
        AABB box = AABB.ofSize(center, z ? w.width() : .21, w.height(), z ? .21 : w.width());
        var buffers = mc.renderBuffers().bufferSource();
        for (int i = 0; i < 3; i++) LevelRenderer.renderLineBox(event.getPoseStack(), buffers.getBuffer(RenderType.lines()),
                box.inflate(.007 * i), preview.valid() ? .15f : 1, preview.valid() ? 1 : .12f, preview.valid() ? .96f : .16f, 1);
        buffers.endBatch(RenderType.lines());
    }
    @SubscribeEvent public static void guide(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (preview == null || mc.screen != null) return;
        Wall w = preview.wall();
        String text = (preview.first() ? "①  选择起点" : "②  " + w.width() + " × " + w.height()) + "   /   "
                + (!preview.valid() ? preview.error() : preview.first() ? "3×2 · 4×2 · 4×3 · 5×3" : "右键展开")
                + (preview.first() ? "" : "   ·   潜行右键重置");
        event.getGuiGraphics().drawCenteredString(mc.font, text, event.getWindow().getGuiScaledWidth() / 2,
                event.getWindow().getGuiScaledHeight() / 2 + 24, preview.valid() ? 0x7affff : 0xff5555);
    }
}
