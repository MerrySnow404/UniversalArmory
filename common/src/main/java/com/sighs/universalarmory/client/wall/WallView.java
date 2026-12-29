package com.sighs.universalarmory.client.wall;

import com.sighs.universalarmory.armory.*;
import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import com.sighs.universalarmory.favorite.Favorites;
import com.sighs.universalarmory.wall.Wall;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

public final class WallView extends Screen {
    public final Wall wall;
    final ArmoryBlockEntity root;
    private final boolean originalHud;
    private long opened = System.nanoTime(), closing, generation, messageUntil;
    private float departure;
    private int page, stockTotal;
    private List<String> stockTypes = List.of();
    private boolean pending;
    private final int[] homePages = new int[SIDE];
    private int gridPage;
    int activeRow = 1;
    private int hoveringRow = -1;
    private long hoverStart;
    private float hoverX, hoverY;
    private static final int STOCK_BATCH = 96;
    final List<Hit> hits = new ArrayList<>();
    final List<ArmoryEntry> stock = new ArrayList<>();
    final PartRack rack = new PartRack();
    PartRack.Part carrying, submitted, flying;
    long flight, returning;
    float fromX, fromY, partX, partY;
    final java.util.Map<String, org.joml.Vector3f> anchors = new java.util.HashMap<>();
    private Runnable pointClick;
    private boolean rotating;
    private float startX, startY;
    private boolean dragged;
    boolean searching;
    record Hit(float x, float y, float w, float h, Runnable action) {
        boolean contains(float u, float v) { return u >= x && u < x + w && v >= y && v < y + h; }
    }
    static final int SIDE = 4, CELLS = SIDE * SIDE, TOP = 40, HEIGHT = 138;
    static final int FOOTER = TOP + SIDE * HEIGHT;
    int row = -1;
    String filter = "", message = "";
    ArmoryEntry focus;
    float yaw, pitch, zoom = 1, targetYaw, targetPitch, targetZoom = 1;
    long transition, turn;
    int moving = -1;
    boolean bag;
    private double mx, my;
    final float[] lifts = new float[CELLS];
    private int spinning = -1;
    private long spinStart;
    float spin(int slot, boolean hot) {
        if (!hot) {
            if (spinning == slot) spinning = -1;
            return -28;
        }
        if (spinning != slot) { spinning = slot; spinStart = System.nanoTime(); }
        return -28 + (System.nanoTime() - spinStart) / 8_000_000f % 360;
    }
    void openBag() { bag = true; turn = System.nanoTime(); gridPage = 0; }
    float pointerX() { return u(); }
    float pointerY() { return v(); }
    float lift(int index, boolean over) {
        return lifts[index] += ((over ? 1 : 0) - lifts[index]) * .22f;
    }

    public WallView(ArmoryBlockEntity root) {
        super(Component.translatable("block.universalarmory.wall_armory"));
        this.root = root;
        wall = root.wall;
        var mc = Minecraft.getInstance();
        originalHud = mc.options.hideGui;
        mc.options.hideGui = true;
        stock.addAll(root.display);
        stockTotal = stock.size();
        refresh();
    }
    private double aspect() {
        var window = Minecraft.getInstance().getWindow();
        return (double)window.getWidth() / Math.max(1, window.getHeight());
    }
    private double coverage() {
        double ratio = wall.width() / (wall.height() * aspect());
        return Math.min(Math.sqrt(.8 / ratio), .96 / Math.max(1, ratio));
    }
    public Vec3 eye() { return wall.center().relative(wall.face(), wall.height() / (2 * coverage() * Math.tan(Math.PI / 6))); }
    static float ease(long start, int millis) {
        float t = Mth.clamp((System.nanoTime() - start) / (millis * 1_000_000f), 0, 1);
        return t * t * (3 - 2 * t);
    }
    public float travel() { return closing == 0 ? ease(opened, 680) : departure * (1 - ease(closing, 460)); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        if (closing != 0 || returning != 0) return;
        if (focus != null || bag || row != -1) { back(); return; }
        departure = travel();
        closing = System.nanoTime();
    }
    void back() {
        carrying = null;
        searching = rotating = false;
        spinning = -1;
        message = "";
        transition = System.nanoTime();
        pointClick = null;
        if (focus != null) {
            if (returning == 0) returning = transition;
            hits.clear();
            submitted = flying = null;
        }
        else if (bag) bag = false;
        else {
            boolean resetStock = row == 0 && (!filter.isEmpty() || page != 0 || pending || homePages[0] * SIDE >= STOCK_BATCH);
            row = -1; filter = "";
            if (resetStock) { homePages[0] = 0; requestBatch(0); }
        }
    }
    @Override public void removed() {
        minecraft.options.hideGui = originalHud;
        if (wall.origin().equals(ArmoryClientState.position())) {
            if (minecraft.getConnection() != null) ArmoryNetwork.request("close", -1, "", 0, 0);
            ArmoryClientState.close();
            if (minecraft.player != null) ArmoryManager.unbind(minecraft.player);
        }
    }
    @Override public void tick() {
        if (root.isRemoved() || minecraft.level != root.getLevel() || minecraft.player == null || !minecraft.player.isAlive()
                || minecraft.player.distanceToSqr(Vec3.atCenterOf(wall.origin())) > 64 || closing != 0 && travel() == 0) {
            minecraft.setScreen(null);
            return;
        }
        if (returning != 0 && ease(returning, 320) == 1) {
            returning = 0;
            focus = null;
            hits.clear();
        }
        if (messageUntil < System.nanoTime()) message = "";
        if (generation == ArmoryClientState.generation()) return;
        generation = ArmoryClientState.generation();
        var result = ArmoryClientState.snapshot();
        if (!result.contains("ResponseId")) return;
        pending = false;
        if (result.contains("Error")) { submitted = null; notice(result.getString("Error")); return; }
        page = result.getInt("Page");
        stockTotal = result.getInt("MatchCount");
        stockTypes = result.getCompound("TypeCounts").getAllKeys().stream().filter(s -> !s.isEmpty()).sorted().toList();
        stock.clear();
        for (var entry : result.getList("Entries", Tag.TAG_COMPOUND)) stock.add(entry((CompoundTag)entry));
        if (focus == null || returning != 0) return;
        if (result.contains("OperationResult")) {
            focus = entry(result.getCompound("OperationResult"));
            anchors.clear();
            flying = submitted;
            flight = System.nanoTime();
        }
        carrying = null;
        submitted = null;
        rack.load(focus, result, false);
    }
    private ArmoryEntry entry(CompoundTag n) {
        return new ArmoryEntry(n.getString("Key"), ItemStack.of(n.getCompound("Item")), new BigInteger(n.getString("Quantity")),
                List.of(n.getString("Id")), ArmoryEntry.Origin.INVENTORY, -1);
    }
    private void notice(String text) { message = text; messageUntil = System.nanoTime() + 2_500_000_000L; }
    private void configure() {
        var data = ArmoryQueryCodec.encode(ArmoryQuery.Filter.forKind(ArmoryItemIdentity.Kind.GUN), ArmoryQuery.Sort.ID, false, STOCK_BATCH);
        if (row == 0 && !filter.isEmpty()) {
            var types = new net.minecraft.nbt.ListTag();
            types.add(net.minecraft.nbt.StringTag.valueOf(filter));
            data.put("Types", types);
        }
        if (focus != null && stored()) data.putString("FocusKey", focus.key());
        ArmoryClientState.configure(data);
        pending = true;
    }
    private void refresh() { configure(); ArmoryNetwork.request("refresh", -1, "", 0, page); }
    void inspect(ArmoryEntry gun, int slot) {
        if (pending || focus != null) return;
        java.util.Arrays.fill(lifts, 0);
        fromX = 320 + 240 * (slot % SIDE);
        fromY = TOP + HEIGHT * (slot / SIDE) + HEIGHT / 2f;
        anchors.clear();
        returning = 0;
        hits.clear();
        transition = System.nanoTime();
        focus = gun;
        yaw = pitch = targetPitch = targetYaw = 0;
        zoom = targetZoom = 1;
        com.sighs.universalarmory.favorite.RecentViews.record(gun.stack());
        Blueprint.invalidateFavorites();
        spinning = -1;
        rack.load(gun, null, true);
        if (stored()) refresh();
    }
    boolean stored() { return focus != null && !focus.inventoryIds().isEmpty(); }
    void favorite(ArmoryEntry gun) {
        var repo = Favorites.global();
        var stack = gun.stack();
        boolean remove = repo.containsFavorite(stack);
        boolean ok = remove ? repo.removeFavorite(stack) : repo.addFavorite(stack);
        notice(ok ? remove ? "已取消收藏" : "已挂入收藏夹" : "无法更改收藏");
        Blueprint.invalidateFavorites();
    }
    void take() {
        if (pending || !stored()) return;
        String id = focus.inventoryIds().get(0);
        back();
        focus = null;
        returning = 0;
        hits.clear();
        configure();
        ArmoryNetwork.request("withdraw", -1, id, 1, page);
    }
    void put(int slot) {
        if (pending) return;
        configure();
        ArmoryNetwork.request("deposit", slot, "", 1, page);
        transition = System.nanoTime();
        bag = false;
    }
    void operate(String action, CompoundTag part) {
        if (pending || !stored()) return;
        var op = new CompoundTag();
        if (part != null && part.contains("Sbw")) {
            var copy = focus.stack();
            try {
                if (!SuperbWarfareAttachmentAdapter.apply(copy, part.getString("Sbw"), part.getInt("Choice"))) {
                    notice("该方案不可用"); return;
                }
                op.putString("Code", com.sighs.universalarmory.template.GunTemplateCodecs.share().exportCode(copy, focus.name()));
                action = "apply-code";
            } catch (IllegalStateException | IllegalArgumentException e) { notice(e.getMessage()); return; }
        } else if (part != null) {
            op.putString("Slot", part.getString("Type"));
            op.putString("Attachment", part.getString("Id"));
            if (part.getBoolean("Craftable") && part.getLong("Idle") == 0) op.putString("Recipe", part.getString("Recipe"));
        }
        configure();
        ArmoryNetwork.operate(action, focus.inventoryIds().get(0), op, page);
    }
    private final int[] homeCounts = new int[SIDE];
    private int gridCount;
    private boolean overview() { return !bag && row < 0; }
    int count(int source, int localSize) { return source == 0 ? stockTotal : localSize; }
    int currentPage() { return overview() ? homePages[activeRow] : gridPage; }
    private static int pages(int total, int size) { return Math.max(1, (total + size - 1) / size); }
    int pages() { return overview() ? pages(homeCounts[activeRow], SIDE) : pages(gridCount, CELLS); }
    int first(int source, int localSize) {
        int total = count(source, localSize);
        int start;
        if (overview()) {
            homeCounts[source] = total;
            homePages[source] = Math.min(homePages[source], pages(total, SIDE) - 1);
            start = homePages[source] * SIDE;
        } else {
            gridCount = total;
            gridPage = Math.min(gridPage, pages(total, CELLS) - 1);
            start = gridPage * CELLS;
        }
        return source == 0 ? start - page * STOCK_BATCH : start;
    }
    void trackRow() {
        int lane = v() >= TOP && v() < FOOTER && u() >= 40 && u() < 1160 ? (int)((v() - TOP) / HEIGHT) : -1;
        if (hoveringRow != lane || Math.hypot(u() - hoverX, v() - hoverY) > 12) {
            hoveringRow = lane;
            hoverX = u(); hoverY = v();
            hoverStart = System.nanoTime();
        }
        if (lane >= 0 && System.nanoTime() - hoverStart > 140_000_000L) activeRow = lane;
    }
    void turnPage(int step) {
        if (pending) return;
        int next = currentPage() + step;
        if (next < 0 || next >= pages()) return;
        int source = overview() ? activeRow : row;
        if (overview()) homePages[source] = next;
        else gridPage = next;
        moving = source;
        turn = System.nanoTime();
        if (source == 0) {
            int batch = next * (overview() ? SIDE : CELLS) / STOCK_BATCH;
            if (batch != page) requestBatch(batch);
        }
    }
    private void requestBatch(int batch) {
        configure();
        ArmoryNetwork.request("refresh", -1, "", 0, batch);
    }
    void openRow(int index) {
        if (pending) return;
        message = "";
        activeRow = row = index;
        filter = "";
        gridPage = 0;
        if (row == 0 && page != 0) requestBatch(0);
    }
    void nextType(List<ArmoryEntry> list) {
        if (pending) return;
        var types = row == 0 ? stockTypes : list.stream().map(ArmoryEntry::type).filter(s -> !s.isBlank()).distinct().sorted().toList();
        int next = types.indexOf(filter) + 1;
        filter = next < types.size() ? types.get(next) : "";
        gridPage = 0;
        if (row == 0) requestBatch(0);
    }
    private float u() { return (float)(600 + (mx / width - .5) * 1200 * aspect() * wall.height() / wall.width() / coverage()); }
    private float v() { return (float)(360 + (my / height - .5) * 720 / coverage()); }
    boolean over(Hit h) { return travel() == 1 && h.contains(u(), v()); }
    @Override public void mouseMoved(double x, double y) { mx = x; my = y; }
    @Override public boolean mouseClicked(double x, double y, int button) {
        mouseMoved(x, y);
        if (returning != 0 || submitted != null) return true;
        if (button == 1 && searching) { searching = false; return true; }
        pointClick = null;
        searching = false;
        carrying = null;
        rotating = false;
        if (button == 1) { onClose(); return true; }
        if (travel() != 1 || button != 0) return true;
        startX = u(); startY = v(); dragged = false;
        rotating = focus != null && overGun();
        for (var h : hits) if (over(h)) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, .35f));
            if (rotating) pointClick = h.action;
            else h.action.run();
            return true;
        }
        return true;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        mouseMoved(x, y);
        if (Math.hypot(u() - startX, v() - startY) > 5) dragged = true;
        if (focus != null && button == 0 && rotating) {
            targetYaw += dx * 280 / width;
            targetPitch = Mth.clamp(targetPitch + (float)dy * 180 / height, -65, 65);
        }
        return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        mouseMoved(x, y);
        rotating = false;
        if (pointClick != null && !dragged && button == 0 && Math.hypot(u() - startX, v() - startY) <= 5) pointClick.run();
        pointClick = null;
        var part = carrying;
        carrying = null;
        if (part != null && stored() && (dragged ? overGun() : Math.hypot(u() - startX, v() - startY) <= 5)) {
            if (!part.usable()) notice(part.option().getString("Reason"));
            else if (!part.installed() || part.bone() == null) {
                operate(part.installed() ? "uninstall" : "install", part.option());
                if (pending) submitted = part;
            }
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (carrying != null || returning != 0 || submitted != null) return true;
        mouseMoved(x, y);
        if (travel() != 1) return true;
        int step = delta > 0 ? -1 : 1;
        if (focus == null) {
            if (overview() && v() >= TOP && v() < FOOTER) activeRow = (int)((v() - TOP) / HEIGHT);
            turnPage(step);
        }
        else if (overGun()) targetZoom = Mth.clamp(targetZoom + (float)delta * .08f, .65f, 1.15f);
        else if (u() > 728) rack.turn(step);
        return true;
    }
    private boolean overGun() { return Math.abs(u() - 378) <= 340 && Math.abs(v() - 312) <= 211; }
    boolean dragging() { return dragged; }
    boolean turning() { return rotating && dragged; }
    void pick(PartRack.Part part, float x, float y) {
        partX = x; partY = y;
        if (!stored()) notice("图纸样本，请从库存选择实物改装");
        else if (!pending) carrying = part;
    }
    @Override public boolean charTyped(char ch, int modifiers) {
        if (!searching) return super.charTyped(ch, modifiers);
        if (!Character.isISOControl(ch) && rack.query.length() < 48) { rack.query += ch; rack.filter(); }
        return true;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (!searching) return super.keyPressed(key, scan, modifiers);
        if (key == 256 || key == 257) { searching = false; return true; }
        if (key == 259 && !rack.query.isEmpty()) rack.query = rack.query.substring(0, rack.query.length() - 1);
        if (isPaste(key)) {
            var text = minecraft.keyboardHandler.getClipboard().strip();
            rack.query = text.substring(0, Math.min(48, text.length()));
        }
        rack.filter();
        return true;
    }
}
