package com.sighs.universalarmory.client.wall;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.sighs.universalarmory.armory.ArmoryItemIdentity;
import com.sighs.universalarmory.armory.PreviewHand;
import com.tacz.guns.api.TimelessAPI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;

final class MountedModel {
    private static final Map<String, Bounds> CACHE = new LinkedHashMap<>(128, .75f, true);
    private static final int LIGHT = LightTexture.FULL_BRIGHT, OVERLAY = OverlayTexture.NO_OVERLAY;
    static void clear() { CACHE.clear(); }

    static Bounds measure(ItemStack stack, ItemStack host) {
        String key = ArmoryItemIdentity.key(stack);
        if (!host.isEmpty()) key += "@" + ArmoryItemIdentity.resourceId(host);
        var bounds = CACHE.get(key);
        if (bounds == null) {
            bounds = new Bounds();
            render(new PoseStack(), bounds, stack, host);
            bounds.fit(stack);
            if (CACHE.size() >= 256) CACHE.remove(CACHE.keySet().iterator().next());
            CACHE.put(key, bounds);
        }
        return bounds;
    }

    record RackFit(Vector3f center, float scale, float yaw) {
        void draw(PoseStack pose, MultiBufferSource buffers, ItemStack stack) {
            if (scale <= 0) return;
            pose.mulPose(Axis.YP.rotation(yaw));
            pose.scale(scale, scale, scale);
            pose.translate(-center.x, -center.y, -center.z);
            render(pose, buffers, stack, ItemStack.EMPTY);
        }
    }

    static RackFit rackFit(ItemStack stack, float lift, float aspect, float frameHeight) {
        var bounds = measure(stack, ItemStack.EMPTY);
        var size = bounds.rackSize;
        if (size == null) return new RackFit(new Vector3f(), 0, 0);
        float yaw = (float)Math.toRadians(-9 * lift);
        float width = size.x * (float)Math.cos(yaw) + size.z * Math.abs((float)Math.sin(yaw));
        float available = 172 + 6 * lift;
        float height = (frameHeight - 38) / aspect;
        float fitScale = Math.min(available * bounds.widthLimit / Math.max(.01f, width), height / Math.max(.01f, size.y));
        float referenceScale = Math.min(available / 500, height / 160) * bounds.previewScale;
        float scale = Math.min(fitScale, referenceScale);
        return new RackFit(bounds.rackCenter, scale, yaw);
    }

    static boolean draw(PoseStack pose, MultiBufferSource buffers, ItemStack stack, float span, float maxHeight,
                        float yaw, float pitch, ItemStack host) {
        var bounds = measure(stack, host);
        if (!bounds.min.isFinite()) return false;
        var size = bounds.max.sub(bounds.min, new Vector3f());
        float scale = Math.min(span / Math.max(.1f, size.x), maxHeight / Math.max(.1f, size.y));
        var center = bounds.min.lerp(bounds.max, .5f, new Vector3f());
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.scale(scale, scale, scale);
        pose.translate(-center.x, -center.y, -center.z);
        render(pose, buffers, stack, host);
        return true;
    }

    static void render(PoseStack pose, MultiBufferSource buffers, ItemStack stack, ItemStack host) {
        pose.mulPose(Axis.YP.rotationDegrees(-90));
        if (stack.getItem() instanceof com.tacz.guns.api.item.IAttachment attachment) {
            var id = attachment.getAttachmentId(stack);
            var index = TimelessAPI.getClientAttachmentIndex(id).orElse(null);
            var variant = TimelessAPI.getClientAttachmentVariantIndex(stack).orElse(null);
            var model = variant == null ? null : variant.getAttachmentModel();
            var texture = variant == null ? null : variant.getModelTexture();
            if (index != null && (model == null || texture == null)) {
                model = index.getAttachmentModel();
                texture = index.getModelTexture();
            }
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            if (model == null || texture == null) {
                if (host.isEmpty() || index == null || index.getAdapterNodeName() == null) return;
                var gun = TimelessAPI.getGunDisplay(host).orElse(null);
                if (gun == null || gun.getGunModel() == null) return;
                var node = gun.getGunModel().getNode(index.getAdapterNodeName());
                if (node == null) return;
                boolean visible = node.visible;
                try {
                    node.visible = true;
                    node.render(pose, ItemDisplayContext.FIXED, buffers.getBuffer(RenderType.entityCutoutNoCull(gun.getModelTexture())), LIGHT, OVERLAY);
                } finally { node.visible = visible; }
                return;
            }
            model.render(stack, host, pose, ItemDisplayContext.FIXED, RenderType.entityCutoutNoCull(texture), LIGHT, OVERLAY, 1, buffers);
            return;
        }
        if (ArmoryItemIdentity.isSuperbWarfareGun(stack)) {
            var mc = Minecraft.getInstance();
            new PreviewHand(mc.player, stack).render(() -> mc.getItemRenderer().renderStatic(stack,
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, LIGHT, OVERLAY, pose, buffers, mc.level, 0));
            return;
        }
        var display = TimelessAPI.getGunDisplay(stack).orElse(null);
        if (display == null || display.getGunModel() == null) return;
        var model = display.getGunModel();
        boolean hands = model.getRenderHand();
        try {
            model.setRenderHand(false);
            pose.translate(0, 1.5, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            model.render(pose, stack, ItemDisplayContext.FIXED, RenderType.entityCutout(display.getModelTexture()), LIGHT, OVERLAY, buffers);
        } finally {
            model.setRenderHand(hands);
            model.cleanAnimationTransform();
        }
    }

    static class Bounds implements MultiBufferSource, VertexConsumer {
        final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
        float[][] samples = new float[3][1024];
        int count;
        Vector3f rackCenter, rackSize;
        private float widthLimit, previewScale;

        private void measureRack() {
            var low = new Vector3f(Float.POSITIVE_INFINITY);
            var high = new Vector3f(Float.NEGATIVE_INFINITY);
            for (int i = 0; i + 3 < count; i += 4) {
                float ax = samples[0][i + 2] - samples[0][i];
                float ay = samples[1][i + 2] - samples[1][i];
                float bx = samples[0][i + 3] - samples[0][i + 1];
                float by = samples[1][i + 3] - samples[1][i + 1];
                if (Math.abs(ax * by - ay * bx) < 1e-6f) continue;
                for (int v = i; v < i + 4; v++) {
                    for (int axis = 0; axis < 3; axis++) {
                        float value = samples[axis][v];
                        low.setComponent(axis, Math.min(value, low.get(axis)));
                        high.setComponent(axis, Math.max(value, high.get(axis)));
                    }
                }
            }
            if (!low.isFinite()) { low.set(min); high.set(max); }
            rackSize = high.sub(low, new Vector3f());
            rackCenter = low.lerp(high, .5f, new Vector3f());
        }

        void fit(ItemStack stack) {
            if (count > 0 && ArmoryItemIdentity.kind(stack) == ArmoryItemIdentity.Kind.GUN) {
                measureRack();
                boolean sbw = ArmoryItemIdentity.isSuperbWarfareGun(stack);
                String type = sbw ? com.sighs.universalarmory.armory.SbwProfile.gunType(stack)
                        : TimelessAPI.getCommonGunIndex(ArmoryItemIdentity.resourceId(stack)).map(index -> index.getPojo().getType()).orElse("");
                widthLimit = switch (type.toUpperCase(java.util.Locale.ROOT).replace("SBW:", "")) {
                    case "HANDGUN", "PISTOL", "REVOLVER" -> .43f;
                    case "SMG", "SUBMACHINE_GUN" -> .78f;
                    default -> 1;
                };
                previewScale = sbw ? 529.0f : 230.4f;
            }
            if (count > 100) for (int axis = 0; axis < 3; axis++) {
                float[] values = samples[axis];
                java.util.Arrays.sort(values, 0, count);
                int first = 0, last = count - 1;
                float gap = Math.max(.025f, (values[3 * count / 4] - values[count / 4]) * .65f);
                for (int i = 1; i <= count / 5; i++) {
                    if (values[i] - values[i - 1] > gap) first = i;
                    if (values[count - i] - values[count - i - 1] > gap) last = count - i - 1;
                }
                float low = values[Math.max(first, count / 25)], high = values[Math.min(last, count - count / 25 - 1)];
                float margin = Math.max(.03f, (high - low) * .35f);
                min.setComponent(axis, Math.max(values[first], low - margin));
                max.setComponent(axis, Math.min(values[last], high + margin));
            }
            samples = null;
        }
        public VertexConsumer getBuffer(RenderType type) { return this; }
        public VertexConsumer vertex(double x, double y, double z) {
            if (count == samples[0].length) for (int i = 0; i < 3; i++) samples[i] = java.util.Arrays.copyOf(samples[i], count * 2);
            samples[0][count] = (float)x;
            samples[1][count] = (float)y;
            samples[2][count++] = (float)z;
            min.set(Math.min(min.x, (float)x), Math.min(min.y, (float)y), Math.min(min.z, (float)z));
            max.set(Math.max(max.x, (float)x), Math.max(max.y, (float)y), Math.max(max.z, (float)z));
            return this;
        }
        public VertexConsumer color(int r, int g, int b, int a) { return this; }
        public VertexConsumer uv(float u, float v) { return this; }
        public VertexConsumer overlayCoords(int u, int v) { return this; }
        public VertexConsumer uv2(int u, int v) { return this; }
        public VertexConsumer normal(float x, float y, float z) { return this; }
        public void endVertex() { }
        public void defaultColor(int r, int g, int b, int a) { }
        public void unsetDefaultColor() { }
    }
}
