package com.sighs.universalarmory.client.wall;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sighs.universalarmory.armory.*;
import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import com.sighs.universalarmory.favorite.Favorites;
import com.sighs.universalarmory.favorite.RecentViews;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.regex.Pattern;

import static com.sighs.universalarmory.client.wall.WallView.*;

public final class Blueprint {
    private static final ResourceLocation PAPER = new ResourceLocation("universalarmory", "textures/wall/sheet.png");
    static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");
    private static final String[] LABEL = {"库存", "图鉴", "收藏夹", "最近检视"};
    private static final String[] INDEX = {"STOCK", "INDEX", "SAVED", "RECENT"};
    private static final int LIGHT = LightTexture.FULL_BRIGHT, OVERLAY = OverlayTexture.NO_OVERLAY;
    private static final Minecraft MC = Minecraft.getInstance();
    static int chalk, dimension, guide, brass, steel;
    private static java.lang.ref.WeakReference<Object> world = new java.lang.ref.WeakReference<>(null);
    public static void reload() { world.clear(); MountedModel.clear(); Draft.clear(); }
    private static List<ArmoryEntry> catalogue, favorites, recent;
    private static long favoriteTick;
    private final ArmoryBlockEntity root;
    final WallView view;
    final PoseStack pose;
    final MultiBufferSource buffers;
    private final float partial;
    private float depth;
    private String hoveredName, hoveredInfo;

    private static void palette() {
        Map<String,Integer> colors = new HashMap<>();
        var pattern = Pattern.compile("--([a-z]+):\\s*#([0-9a-fA-F]{6})");
        try (var reader = MC.getResourceManager().openAsReader(new ResourceLocation("universalarmory", "wall/blueprint.css"))) {
            reader.lines().forEach(line -> {
                var match = pattern.matcher(line);
                if (match.find()) colors.put(match.group(1), Integer.parseInt(match.group(2), 16));
            });
        } catch (java.io.IOException ignored) { }
        chalk = colors.getOrDefault("chalk", 0xf0fbff);
        dimension = colors.getOrDefault("dimension", 0x9de2ff);
        guide = colors.getOrDefault("guide", 0x528fc6);
        brass = colors.getOrDefault("brass", 0xffcd68);
        steel = colors.getOrDefault("steel", 0x162e4a);
    }
    static void invalidateFavorites() { favorites = null; }
    private static List<ArmoryEntry> guns(List<ArmoryEntry> entries) {
        return entries.stream().filter(entry -> entry.kind() == ArmoryItemIdentity.Kind.GUN).toList();
    }
    private Blueprint(ArmoryBlockEntity root, PoseStack pose, MultiBufferSource buffers, float partial) {
        this.root = root;
        this.pose = pose;
        this.buffers = buffers;
        this.partial = partial;
        view = MC.screen instanceof WallView v && v.root == root ? v : null;
        if (world.get() != MC.level) {
            world = new java.lang.ref.WeakReference<>(MC.level);
            catalogue = guns(ArmoryEntries.catalogue());
            favorites = null;
            palette();
        }
        if (favorites == null || root.getLevel().getGameTime() - favoriteTick > 40) {
            favorites = guns(ArmoryEntries.remembered(Favorites.global().getFavorites(), ArmoryEntry.Origin.FAVORITE));
            recent = guns(ArmoryEntries.remembered(RecentViews.items(), ArmoryEntry.Origin.RECENT));
            favoriteTick = root.getLevel().getGameTime();
        }
    }
    static int offset(ArmoryBlockEntity root, int row) { return (int)(root.getLevel().getGameTime() / (95 + row * 16)); }
    public static void render(ArmoryBlockEntity root, PoseStack poses, MultiBufferSource buffers, float tick) {
        var wall = root.wall;
        var eye = MC.gameRenderer.getMainCamera().getPosition();
        Vec3 delta = eye.subtract(wall.center());
        if (delta.dot(Vec3.atLowerCornerOf(wall.face().getNormal())) < 0 || delta.lengthSqr() > 1024) return;
        poses.pushPose();
        var center = wall.center().subtract(Vec3.atLowerCornerOf(root.getBlockPos()));
        poses.translate(center.x, center.y, center.z);
        poses.mulPose(Axis.YP.rotationDegrees(-wall.face().toYRot()));
        poses.scale(wall.width() / 1200f, -wall.height() / 720f, wall.width() / 1200f);
        poses.translate(-600, -360, .25);
        new Blueprint(root, poses, buffers, tick).draw();
        poses.popPose();
    }
    private void draw() {
        quad(PAPER, 0, 0, 1200, 720, 0xffffff, 0);
        if (view != null) view.hits.clear();
        if (view != null && view.focus != null) new Assembly(this).draw();
        else if (view != null && view.bag) bag();
        else if (view != null && view.row >= 0) index();
        else {
            if (view != null) view.trackRow();
            for (int i = 0; i < SIDE; i++) rail(i, source(i), i, true);
            if (view != null) footer(LABEL[view.activeRow]);
        }
        if (view != null && !view.message.isBlank()) {
            float x = view.focus == null ? 600 : 375, y = view.focus == null ? 360 : 522;
            float width = Math.min(450, MC.font.width(view.message) * 2 + 40);
            quad(WHITE, x - width / 2, y - 16, width, 32, steel, 4);
            label(view.message, x, y, 17, width - 20, brass, 5, false);
        }
    }
    private List<ArmoryEntry> source(int row) {
        return switch (row) { case 0 -> view == null ? root.display : view.stock; case 1 -> catalogue; case 2 -> favorites; default -> recent; };
    }
    private void index() {
        int row = view.row;
        var all = source(row);
        var matches = row == 0 || view.filter.isEmpty() ? all : all.stream().filter(e -> e.type().equals(view.filter)).toList();
        text(LABEL[row], 116, 110, 26, 140, chalk);
        text("/  " + view.count(row, matches.size()), 116, 155, 19, 134, brass);
        button("类别", 116, 260, 132, () -> view.nextType(all));
        text(view.filter.isEmpty() ? "全部" : view.filter, 116, 306, 18, 140, dimension);
        button("归位", 116, 530, 132, view::back);
        for (int i = 0; i < SIDE; i++) rail(row, matches, i, false);
        footer(LABEL[row]);
    }
    private void footer(String source) {
        line(45, FOOTER, 1110, 2, dimension);
        line(52, FOOTER + 16, 4, 56, hoveredName == null ? guide : brass);
        line(866, FOOTER + 15, 1, 59, guide);
        if (hoveredName == null) {
            left(source, 74, 624, 22, 780, chalk);
            left("悬停查看完整名称与信息", 74, 655, 16, 780, dimension);
        } else {
            left(hoveredName, 74, 624, 23, 773, brass);
            left(hoveredInfo, 74, 655, 16, 773, dimension);
        }
        int page = view.currentPage(), count = view.pages();
        text(source + "    " + (page + 1) + " / " + count, 1012, 636, 18, 133, chalk);
        pageArrow(911, -1, page > 0);
        pageArrow(1113, 1, page + 1 < count);
    }
    private void pageArrow(int x, int direction, boolean enabled) {
        String arrow = direction < 0 ? "<" : ">";
        if (enabled) button(arrow, x, 636, 54, () -> view.turnPage(direction));
        else {
            bracket(x, 636, 54, 38, guide);
            text(arrow, x, 636, 17, 36, guide);
        }
    }
    private void rail(int row, List<ArmoryEntry> list, int lane, boolean home) {
        int y = TOP + height() * lane, mid = y + height() / 2;
        if (home) {
            boolean hot = hit(42, y, 148, row == 0 ? 88 : height(), () -> view.openRow(row));
            text("0" + (row + 1) + "   " + INDEX[row], 116, mid - 36, 16, 134, hot ? brass : dimension);
            text(LABEL[row], 116, mid, 25, 134, hot ? brass : chalk);
            if (view != null && row == 0) button("+ 入库", 116, mid + 42, 120, view::openBag);
            else text("/   " + list.size(), 116, mid + 38, 17, 120, brass);
        }
        boolean active = home && view != null && view.activeRow == row;
        line(194, y + 10, active ? 3 : 1, height() - 20, active ? brass : guide);
        if (lane > 0) line(home ? 45 : 207, y, home ? 1110 : 948, 1, guide);
        int base = view == null ? offset(root, row) : view.first(row, list.size());
        float phase = view == null ? Math.min(1, (root.getLevel().getGameTime() % (95 + row * 16) + partial) / 10f)
                : view.moving == row ? ease(view.turn, 220) : 1;
        for (int col = 0; col < SIDE; col++) {
            int slot = lane * SIDE + col;
            int index = home ? col : slot;
            if (index >= list.size() || view != null && (base < 0 || base + index >= list.size())) { empty(slot); continue; }
            var gun = list.get(Math.floorMod(base + index, list.size()));
            cell(slot, gun.stack(), gun, () -> view.inspect(gun, slot), phase);
        }
    }
    private int height() { return view == null ? 160 : HEIGHT; }
    private void empty(int slot) {
        bracket(320 + 240 * (slot % SIDE), TOP + height() * (slot / SIDE) + height() / 2, 214, height() - 30, guide);
    }
    private void cell(int slot, ItemStack stack, ArmoryEntry gun, Runnable action, float phase) {
        int x = 320 + 240 * (slot % SIDE), y = TOP + height() * (slot / SIDE);
        int center = y + height() / 2;
        boolean hot = hit(x - 118, y + 3, 236, height() - 6, action);
        if (hot) {
            hoveredName = gun == null ? stack.getHoverName().getString() + "  ×" + stack.getCount() : gun.name();
            if (gun == null) hoveredInfo = "入库    /    " + ArmoryItemIdentity.resourceId(stack);
            else {
                String ammo = gun.ammoId();
                hoveredInfo = gun.type().toUpperCase(Locale.ROOT) + "    /    " + gun.resourceId()
                        + (ammo.isBlank() ? "" : "    /    弹药  " + ammo)
                        + (gun.quantity().signum() > 0 ? "    /    库存  ×" + gun.quantity() : "");
            }
        }
        int c = hot ? brass : guide;
        bracket(x, center, 214, height() - 30, c);
        float lift = view == null ? 0 : view.lift(slot, hot);
        float cx = x + 7 * (1 - phase), cy = center - 3 * lift;
        float z = 23 + 25 * lift;
        if (ArmoryItemIdentity.kind(stack) == ArmoryItemIdentity.Kind.GUN) {
            float aspect = root.wall.width() * .6f / root.wall.height();
            var fit = MountedModel.rackFit(stack, lift, aspect, height() - 30);
            pose.pushPose();
            try {
                align(cx, cy, z);
                fit.draw(pose, buffers, stack);
            } finally { pose.popPose(); }
        } else if (ArmoryItemIdentity.kind(stack) == ArmoryItemIdentity.Kind.ATTACHMENT) {
            model(stack, cx, cy, 103, 68, 60, view.spin(slot, hot), 12);
        } else {
            pose.pushPose();
            pose.translate(cx, cy, z);
            pose.scale(68, -68, 68);
            MC.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, LIGHT, OVERLAY, pose, buffers, MC.level, 0);
            pose.popPose();
        }
    }
    private void bag() {
        var slots = new ArrayList<Integer>();
        var items = MC.player.getInventory().items;
        for (int i = 0; i < items.size(); i++) {
            var kind = ArmoryItemIdentity.kind(items.get(i));
            if (kind == ArmoryItemIdentity.Kind.GUN || kind == ArmoryItemIdentity.Kind.AMMO || kind == ArmoryItemIdentity.Kind.ATTACHMENT) slots.add(i);
        }
        text("入库", 116, 112, 26, 135, chalk);
        text("/   " + slots.size(), 116, 154, 18, 132, brass);
        button("归位", 116, 530, 132, view::back);
        int start = view.first(-1, slots.size());
        for (int i = 0; i < CELLS; i++) {
            if (start + i >= slots.size()) { empty(i); continue; }
            int slot = slots.get(start + i);
            var stack = items.get(slot);
            cell(i, stack.copy(), null, () -> view.put(slot), ease(view.turn, 220));
        }
        footer("入库");
    }
    void align(float x, float y, float z) {
        float aspect = root.wall.width() * .6f / root.wall.height();
        float perspective = 1;
        if (view != null) {
            float distance = (float)view.eye().distanceTo(root.wall.center()) * 1200 / root.wall.width();
            perspective -= view.travel() * z / distance;
        }
        pose.translate(600 + (x - 600) * perspective, 360 + (y - 360) * perspective, z);
        pose.scale(perspective, -perspective * aspect, perspective);
    }
    private boolean model(ItemStack stack, float x, float y, float span, float height, float z, float yaw, float pitch) {
        pose.pushPose();
        try {
            align(x, y, z);
            ItemStack host = view != null && view.focus != null && stack.getItem() instanceof com.tacz.guns.api.item.IAttachment
                    ? view.focus.stack() : ItemStack.EMPTY;
            return MountedModel.draw(pose, buffers, stack, span, height * root.wall.height() / (.6f * root.wall.width()), yaw, pitch, host);
        } finally { pose.popPose(); }
    }
    boolean hit(float x, float y, float w, float h, Runnable action) {
        if (view == null) return false;
        var hit = new WallView.Hit(x, y, w, h, action);
        view.hits.add(hit);
        return view.over(hit);
    }
    private void button(String label, int x, int y, int width, Runnable action) {
        boolean hot = hit(x - width * .5f, y - 23, width, 46, action);
        bracket(x, y, width, 38, hot ? brass : dimension);
        text(label, x, y, 17, width - 18, hot ? brass : chalk);
    }
    void bracket(float x, float y, float w, float h, int color) {
        for (int i : new int[]{-1, 1}) for (int j : new int[]{-1, 1}) {
            float a = x + w * i / 2, b = y + h * j / 2;
            line(a - (i > 0 ? 13 : 0), b, 13, 2, color);
            line(a, b - (j > 0 ? 10 : 0), 2, 12, color);
        }
    }
    void text(String label, float x, float y, float size, float max, int color) { label(label, x, y, size, max, color, 2, false); }
    void left(String label, float x, float y, float size, float max, int color) { label(label, x, y, size, max, color, 2, true); }
    void label(String label, float x, float y, float size, float max, int color, float z, boolean left) {
        if (label.isBlank()) return;
        int width = MC.font.width(label);
        float scale = Math.min(size / 9f, max / width);
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(scale, scale, scale);
        MC.font.drawInBatch(label, left ? 0 : -width * .5f, -4, 0xff000000 | color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LIGHT);
        pose.popPose();
    }
    void line(float x, float y, float w, float h, int color) { quad(WHITE, x, y, w, h, color, .6f + (depth += .002f)); }
    void quad(ResourceLocation texture, float x, float y, float w, float h, int color, float z) {
        var out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        for (int i = 0; i < 4; i++) {
            int u = i > 1 ? 1 : 0, v = i == 1 || i == 2 ? 1 : 0;
            out.vertex(pose.last().pose(), x + w * u, y + h * v, z).color(color >> 16 & 255, color >> 8 & 255, color & 255, 255)
                    .uv(u, v).overlayCoords(OVERLAY).uv2(LIGHT).normal(pose.last().normal(), 0, 0, 1).endVertex();
        }
    }
}
