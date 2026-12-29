package com.sighs.universalarmory.client.wall;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sighs.universalarmory.armory.ArmoryItemIdentity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Orthographic projections from the same quad stream as the mounted models. */
final class Draft extends MountedModel.Bounds {
    private static final Map<String, Drawing> CACHE = new LinkedHashMap<>(64, .75f, true);
    private static final int RES = 192;
    private static final Drawing EMPTY = new Drawing(null, new Vector3f(), 0, 0);
    record Drawing(ResourceLocation texture, Vector3f center, float width, float height) {
        float span() { return Math.max(width, height); }
        void draw(Blueprint b, float x, float y, float size, float aspect, float depth, int tint) {
            if (texture == null) return;
            float scale = size / Math.max(width, height * aspect);
            float w = width * scale, h = height * scale * aspect;
            b.quad(texture, x - w / 2, y - h / 2, w, h, tint, depth);
        }
        void release() {
            if (texture != null) Minecraft.getInstance().getTextureManager().release(texture);
        }
    }
    static void clear() {
        CACHE.values().forEach(Drawing::release);
        CACHE.clear();
    }
    private static Drawing cache(String key, Drawing result) {
        if (CACHE.size() >= 128) CACHE.remove(CACHE.keySet().iterator().next()).release();
        CACHE.put(key, result);
        return result;
    }
    static Drawing part(PartRack.Part part, ItemStack host) {
        String key = ArmoryItemIdentity.resourceId(host) + "/" + (part.bone() == null ? ArmoryItemIdentity.key(part.model()) : part.bone());
        var hit = CACHE.get(key);
        if (hit != null) return hit;
        var mesh = new Draft();
        if (part.bone() == null) MountedModel.render(new PoseStack(), mesh, part.model(), host);
        else com.sighs.universalarmory.apricity.element.SbwPartElement.renderMounted(
                ArmoryItemIdentity.resourceId(host), part.bone(), new PoseStack(), mesh, 1);
        return cache(key, mesh.project(null));
    }
    static Drawing difference(ItemStack mounted, ItemStack bare) {
        if (bare.isEmpty() || mounted.isEmpty()) return EMPTY;
        String key = ArmoryItemIdentity.key(mounted) + " minus " + ArmoryItemIdentity.key(bare);
        var hit = CACHE.get(key);
        if (hit != null) return hit;
        var mesh = new Draft();
        MountedModel.render(new PoseStack(), mesh, bare, ItemStack.EMPTY);
        var existing = new HashSet<Long>();
        for (int i = 0; i + 3 < mesh.count; i += 4) existing.add(mesh.hash(i));
        mesh.count = 0;
        MountedModel.render(new PoseStack(), mesh, mounted, ItemStack.EMPTY);
        return cache(key, mesh.project(existing));
    }
    private long hash(int i) {
        long h = 1;
        for (int v = i; v < i + 4; v++) for (var axis : samples) h = h * 1000003 + Math.round(axis[v] * 10000);
        return h;
    }
    private Drawing project(Set<Long> skip) {
        int used = 0;
        min.set(Float.POSITIVE_INFINITY);
        max.set(Float.NEGATIVE_INFINITY);
        float[] x = samples[0], y = samples[1];
        for (int i = 0; i + 3 < count; i += 4) {
            if (skip != null && skip.contains(hash(i))) continue;
            float area = (x[i+2]-x[i])*(y[i+3]-y[i+1]) - (y[i+2]-y[i])*(x[i+3]-x[i+1]);
            if (Math.abs(area) < 1e-7f) continue;
            for (int j = i; j < i + 4; j++) {
                for (int k = 0; k < 3; k++) {
                    float v = samples[k][used] = samples[k][j];
                    min.setComponent(k, Math.min(min.get(k), v));
                    max.setComponent(k, Math.max(max.get(k), v));
                }
                used++;
            }
        }
        if (used == 0) return EMPTY;
        float scale = (RES - 10) / Math.max(max.x - min.x, max.y - min.y);
        int w = 10 + Math.round((max.x - min.x) * scale), h = 10 + Math.round((max.y - min.y) * scale);
        float[] depth = new float[w*h];
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        for (int i = 0; i < used; i++) {
            x[i] = 5 + (x[i] - min.x) * scale;
            y[i] = 5 + (max.y - y[i]) * scale;
        }
        for (int i = 0; i < used; i += 4) {
            triangle(depth, w, i, i + 1, i + 2);
            triangle(depth, w, i, i + 2, i + 3);
        }
        var image = new NativeImage(w, h, true);
        for (int j = 2; j < h-2; j++) for (int i = 2; i < w-2; i++) {
            int p = j*w+i;
            float z = depth[p];
            boolean edge = false, crease = false;
            for (int k = 0; k < 4; k++) {
                int step = k == 0 ? 1 : k == 1 ? -1 : k == 2 ? w : -w;
                float other = depth[p+step*2];
                edge |= Float.isFinite(z) != Float.isFinite(other);
                crease |= (z - other) * scale > 3;
            }
            if (!edge && !Float.isFinite(z)) continue;
            if (skip != null && !edge && (i+j)%16 > 2) continue;
            int shade = edge ? 255 : skip != null ? 194 : crease ? 210 : 100;
            int rgb = !edge && skip == null ? (shade << 16) | (shade * 3 / 4 << 8) | (shade / 2) : shade * 0x10101;
            image.setPixelRGBA(i, j, 0xff000000 | rgb);
        }
        var texture = Minecraft.getInstance().getTextureManager().register("armory_draft", new DynamicTexture(image));
        return new Drawing(texture, min.lerp(max, .5f, new Vector3f()), w / scale, h / scale);
    }
    private void triangle(float[] depth, int width, int a, int b, int c) {
        float[] x = samples[0], y = samples[1], z = samples[2];
        float bx = x[b]-x[a], by = y[b]-y[a], cx = x[c]-x[a], cy = y[c]-y[a];
        float det = bx*cy-by*cx;
        if (Math.abs(det) < 1e-6f) return;
        int right = (int)Math.max(x[a], Math.max(x[b], x[c]));
        int bottom = (int)Math.max(y[a], Math.max(y[b], y[c]));
        int left = (int)Math.min(x[a], Math.min(x[b], x[c]));
        for (int j = (int)Math.min(y[a], Math.min(y[b], y[c])); j <= bottom; j++) for (int i = left; i <= right; i++) {
            float u = ((i-x[a])*cy - (j-y[a])*cx) / det;
            float v = ((j-y[a])*bx - (i-x[a])*by) / det;
            if (u < 0 || v < 0 || u+v > 1) continue;
            int p = j*width+i;
            depth[p] = Math.max(depth[p], z[a] + u*(z[b]-z[a]) + v*(z[c]-z[a]));
        }
    }
}
