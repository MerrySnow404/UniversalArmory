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

import static org.lwjgl.glfw.GLFW.*;

public final class WallView extends Screen {
    public final Wall wall;
    final ArmoryBlockEntity root;
    private final boolean originalHud;
    private long opened = System.nanoTime(), closing, generation, messageUntil;
    private float departure;
    private int page, stockTotal;
    List<String> stockTypes = List.of();
    boolean pending;
    Depot depot = new Depot(this);
    final Batch batch = new Batch(this);
    Order order;
    String ammoStock = "0";
    private final int[] homePages = new int[SIDE];
    private int gridPage;
    private record ReturnPage(Depot depot, int row, int active, int grid, int page, Order order, ArmoryEntry gun,
                              String tab, String query, boolean available, boolean starred, int partPage, float x, float y) {}
    private ReturnPage previous;
    ItemStack compatible = ItemStack.EMPTY;
    PartRack.Part hotPart;
    void lookup(ItemStack part, int source) {
        if (pending || ArmoryItemIdentity.kind(part)!=ArmoryItemIdentity.Kind.ATTACHMENT) return;
        if (previous==null) previous=new ReturnPage(depot,row,activeRow,gridPage,page,order,focus,rack.tab,rack.query,
                rack.available,rack.starred,rack.page,fromX,fromY);
        compatible=part.copy();
        order=null;
        focus=null;
        carrying=flying=hotPart=null;
        searching=rotating=false;
        depot=new Depot(this);
        openRow(source);
    }
    private void restore() {
        var saved=previous;
        previous=null;
        compatible=ItemStack.EMPTY;
        depot=saved.depot;
        activeRow=saved.active;
        row=saved.row;
        gridPage=saved.grid;
        page=saved.page;
        stock.clear();
        hits.clear();
        order=saved.order;
        focus=saved.gun;
        fromX=saved.x; fromY=saved.y;
        if (focus!=null) {
            anchors.clear();
            rack.load(focus,null,true);
            rack.select(saved.tab);
            rack.query=saved.query;
            rack.available=saved.available;
            rack.starred=saved.starred;
            rack.filter();
            rack.page=Math.min(saved.partPage,rack.pages()-1);
            bench.load(true);
            yaw=pitch=targetYaw=targetPitch=0;
            zoom=targetZoom=1;
        }
        if (order!=null) order.quote(); else refresh();
    }
    int activeRow = 1;
    private int hoveringRow = -1;
    private long hoverStart;
    private float hoverX, hoverY;
    private static final int STOCK_BATCH = 96;
    final List<Hit> hits = new ArrayList<>();
    final List<ArmoryEntry> stock = new ArrayList<>();
    final PartRack rack = new PartRack();
    final Workbench bench = new Workbench(this);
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
    String message = "";
    ArmoryEntry focus;
    float yaw, pitch, zoom = 1, targetYaw, targetPitch, targetZoom = 1;
    long transition, turn, waitStart;
    int direction=1;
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
    void openBag() { if (!pending) { bag = true; depot.reset(); restart(); } }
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
        if (order != null || depot.modal() || focus != null || bag || row != -1) { back(); return; }
        departure = travel();
        closing = System.nanoTime();
    }
    void back() {
        if (order != null) { if (!pending) { order = null; message = ""; } hits.clear(); return; }
        if (focus != null && bench.back()) { carrying = null; pointClick = null; rotating = false; message = ""; return; }
        if (depot.back()) { message = ""; hits.clear(); return; }
        if (pending && focus == null) return;
        if (batch.back()) { message=""; return; }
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
        else if (previous!=null) restore();
        else if (bag) { bag = false; depot.reset(); }
        else {
            row = -1;
            depot.reset();
            stock.clear();
            requestBatch(homePages[0] * SIDE / STOCK_BATCH);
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
        batch.response(!result.contains("Error"));
        if (result.contains("Error")) { submitted = null; error(result.getString("Error")); return; }
        if (result.contains("Notice")) notice(result.getString("Notice"));
        ammoStock = result.getString("WallAmmoCount");
        if (result.contains("WallMissing") && order != null) order.missing = result.getLongArray("WallMissing");
        page = result.getInt("Page");
        stockTotal = result.getInt("MatchCount");
        stockTypes = result.getCompound("TypeCounts").getAllKeys().stream().filter(s -> !s.isEmpty()).sorted().toList();
        stock.clear();
        for (var entry : result.getList("Entries", Tag.TAG_COMPOUND)) stock.add(entry((CompoundTag)entry));
        if (result.getCompound("OperationResult").getString("Action").equals("craft")) {
            notice("已制作  ×" + result.getCompound("OperationResult").getString("Quantity"));
            order = null;
            if (stored()) refresh();
            return;
        }
        if (focus == null || returning != 0 || !stored() || order != null) return;
        if (result.contains("OperationResult")) {
            focus = entry(result.getCompound("OperationResult"));
            anchors.clear();
        }
        carrying = null;
        rack.load(focus, result, false);
        bench.load(false);
        if (result.contains("OperationResult")) {
            flying = submitted;
            flight = System.nanoTime();
            notice(switch (result.getCompound("OperationResult").getString("Action")) {
                case "install" -> "已安装";
                case "uninstall" -> "已拆下";
                case "reload" -> "已补弹";
                default -> "配置已应用";
            });
        }
        submitted = null;
    }
    private ArmoryEntry entry(CompoundTag n) {
        return new ArmoryEntry(n.getString("Key"), ItemStack.of(n.getCompound("Item")), new BigInteger(n.getString("Quantity")),
                n.getString("Id").isEmpty() ? List.of() : List.of(n.getString("Id")),
                n.contains("Origin") ? ArmoryEntry.Origin.valueOf(n.getString("Origin")) : ArmoryEntry.Origin.INVENTORY, n.getInt("RecentOrder"));
    }
    boolean failed;
    long notified;
    void notice(String text) {
        failed=false;
        message = text == null || text.isBlank() ? "当前不可用" : text;
        notified = System.nanoTime();
        messageUntil = notified + 2_500_000_000L;
    }
    void error(String text) { notice(text); failed=true; }
    private void configure() {
        var data = ArmoryQueryCodec.encode(ArmoryQuery.Filter.forKind(ArmoryItemIdentity.Kind.GUN), ArmoryQuery.Sort.ID, false, STOCK_BATCH);
        if (row >= 0) depot.configure(data);
        if (focus != null) data.putString("WallAmmo", focus.ammoId());
        if (order != null && order.item.kind() == ArmoryItemIdentity.Kind.AMMO) data.putString("WallAmmo", order.item.ammoId());
        if (focus != null && stored()) data.putString("FocusKey", focus.key());
        ArmoryClientState.configure(data);
        waitStart=System.nanoTime();
        pending = true;
    }
    void refresh() { configure(); ArmoryNetwork.request("refresh", -1, "", 0, page); }
    void quote(CompoundTag quote) {
        configure();
        var options = ArmoryClientState.options();
        options.put("WallQuote", quote);
        ArmoryClientState.configure(options);
        ArmoryNetwork.request("refresh", -1, "", 0, page);
    }
    void send(String action, CompoundTag operation) {
        if (pending) return;
        configure();
        ArmoryNetwork.operate(action,"",operation,page);
    }
    void openOrder(ArmoryEntry item) {
        if (pending || item == null) return;
        searching = false;
        hits.clear();
        order = new Order(this,item);
        order.quote();
    }
    void inspect(ArmoryEntry gun, int slot) {
        if (gun.kind() != ArmoryItemIdentity.Kind.GUN) {
            com.sighs.universalarmory.favorite.RecentViews.record(gun.stack());
            Blueprint.invalidateFavorites();
            openOrder(gun);
            return;
        }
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
        bench.load(true);
        refresh();
    }
    boolean stored() { return focus != null && focus.origin() == ArmoryEntry.Origin.INVENTORY && !focus.inventoryIds().isEmpty(); }
    void favoritePart(PartRack.Part part) {
        if (!part.physical()) return;
        toggleStar(part.model());
        rack.readStars();
        if (rack.starred) rack.filter();
    }
    void favorite(ArmoryEntry gun) {
        toggleStar(gun.stack());
        if (!pending && row >= 0 && (row==2 || depot.starred())) refresh();
    }
    private void toggleStar(ItemStack stack) {
        var repo = Favorites.global();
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
    void withdraw(ArmoryEntry item, int amount) {
        if (pending || item.inventoryIds().isEmpty() || item.origin()!=ArmoryEntry.Origin.INVENTORY) return;
        order = null;
        hits.clear();
        configure();
        ArmoryNetwork.request("withdraw",-1,item.inventoryIds().get(0),amount,page);
    }
    void applyCode(String code) {
        if (pending || !stored()) return;
        var op = new CompoundTag();
        op.putString("Code",code);
        configure();
        ArmoryNetwork.operate("apply-code",focus.inventoryIds().get(0),op,page);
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
            if (part.contains("Source")) op.putString("Source",part.getString("Source"));
            else if (action.equals("install") && part.getBoolean("Craftable") && part.getLong("Idle") == 0) op.putString("Recipe", part.getString("Recipe"));
        }
        configure();
        ArmoryNetwork.operate(action, focus.inventoryIds().get(0), op, page);
    }
    private final int[] homeCounts = new int[SIDE];
    private int gridCount;
    private boolean overview() { return !bag && row < 0; }
    int count(int source, int localSize) { return row >= 0 || source == 0 ? stockTotal : localSize; }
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
        return row >= 0 || source == 0 ? start - page * STOCK_BATCH : start;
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
        direction=step;
        hits.clear();
        batch.frame();
        turn = System.nanoTime();
        if (row >= 0 || source == 0) {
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
        depot.reset();
        depot.apply();
    }
    void restart() {
        hits.clear();
        turn = System.nanoTime();
        moving = row;
        gridPage = 0;
        if (!bag) { stock.clear(); requestBatch(0); }
    }
    private float u() { return (float)(600 + (mx / width - .5) * 1200 * aspect() * wall.height() / wall.width() / coverage()); }
    private float v() { return (float)(360 + (my / height - .5) * 720 / coverage()); }
    boolean over(Hit h) { return travel() == 1 && h.contains(u(), v()); }
    @Override public void mouseMoved(double x, double y) { mx = x; my = y; }
    @Override public boolean mouseClicked(double x, double y, int button) {
        mouseMoved(x, y);
        if (returning != 0 || submitted != null || pending && button == 0) return true;
        if (button == 1 && searching) { searching = false; return true; }
        pointClick = null;
        searching = false;
        carrying = null;
        rotating = false;
        if (button == 1) { onClose(); return true; }
        if (travel() != 1 || button != 0) return true;
        startX = u(); startY = v(); dragged = false;
        rotating = order == null && focus != null && overGun();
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
        bench.release(button == 0 && overGun());
        var part = carrying;
        carrying = null;
        if (part != null && focus != null && !pending && (dragged ? overGun() : Math.hypot(u() - startX, v() - startY) <= 5))
            bench.choose(part);
        return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (carrying != null || bench.draggingSource() || returning != 0 || submitted != null) return true;
        mouseMoved(x, y);
        if (travel() != 1) return true;
        int step = delta > 0 ? -1 : 1;
        if (order != null) { order.scroll(step); return true; }
        if (depot.modal() || batch.modal()) return true;
        if (focus == null) {
            if (overview() && v() >= TOP && v() < FOOTER) activeRow = (int)((v() - TOP) / HEIGHT);
            turnPage(step);
        }
        else if (overGun()) targetZoom = Mth.clamp(targetZoom + (float)delta * .08f, .65f, 1.15f);
        else if (u() > 728) bench.turn(step);
        return true;
    }
    private boolean overGun() { return Math.abs(u() - 378) <= 340 && Math.abs(v() - 312) <= 211; }
    boolean dragging() { return dragged; }
    boolean turning() { return rotating && dragged; }
    void pick(PartRack.Part part, float x, float y) {
        partX = x; partY = y;
        if (!pending) carrying = part;
    }
    private void shortcut(int key,int modifiers) {
        boolean enter=key==GLFW_KEY_ENTER || key==GLFW_KEY_KP_ENTER;
        if (batch.modal()) { if (enter) batch.submit(); return; }
        if (depot.modal()) {
            if (enter) { if (depot.panel) depot.apply(); else depot.commit(); }
            return;
        }
        boolean ctrl=(modifiers & GLFW_MOD_CONTROL)!=0 || hasControlDown();
        boolean shift=(modifiers & GLFW_MOD_SHIFT)!=0 || hasShiftDown();
        boolean grid=batch.grid();
        if (grid && key==GLFW_KEY_M) { if (batch.active) batch.exit(); else batch.start(); return; }
        if (grid && ctrl && key==GLFW_KEY_A) { batch.all(); return; }
        if (grid && row==3 && key==GLFW_KEY_DELETE) { batch.delete(); return; }
        int step=switch (key) {
            case GLFW_KEY_PAGE_UP,GLFW_KEY_LEFT -> -1;
            case GLFW_KEY_PAGE_DOWN,GLFW_KEY_RIGHT -> 1;
            default -> 0;
        };
        if (step!=0 && order==null) {
            if (focus==null) turnPage(step); else bench.turn(step);
            return;
        }
        if (batch.active) {
            if (enter && (bag || row==0)) batch.transfer();
            if (!ctrl && key==GLFW_KEY_F && !bag) batch.star(shift);
            return;
        }
        var entry=order!=null?order.item:focus!=null?focus:batch.hovered==null?null:batch.hovered.entry();
        if (!ctrl && key==GLFW_KEY_F) {
            if (hotPart!=null) favoritePart(hotPart);
            else if (entry!=null) favorite(entry);
            return;
        }
        if (!ctrl && key==GLFW_KEY_G) {
            if (hotPart!=null && hotPart.physical()) lookup(hotPart.model(),shift?0:1);
            else if (entry!=null && entry.kind()==ArmoryItemIdentity.Kind.ATTACHMENT) lookup(entry.stack(),shift?0:1);
            return;
        }
        if (order!=null) return;
        if (ctrl && key==GLFW_KEY_F) {
            if (grid) depot.show(0);
            else if (focus!=null && bench.mode==Workbench.Mode.PARTS) searching=true;
        } else if (isPaste(key)) bench.paste();
        else if (focus!=null && isCopy(key)) bench.copy();
        else if (focus!=null && key==GLFW_KEY_R) { targetYaw=targetPitch=0; targetZoom=1; }
        else if (key>=GLFW_KEY_1 && key<=GLFW_KEY_9) {
            int number=key-GLFW_KEY_1+1;
            if (focus!=null) rack.slots.keySet().stream().filter(k -> rack.number(k)==number).findFirst().ifPresent(bench::slot);
            else if (overview() && number<=SIDE) openRow(number-1);
        }
    }
    @Override public boolean charTyped(char ch, int modifiers) {
        if (depot.editing()) { depot.type(ch); return true; }
        if (!searching) return super.charTyped(ch, modifiers);
        if (!Character.isISOControl(ch) && rack.query.length() < 48) { rack.query += ch; rack.filter(); }
        return true;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (depot.editing()) {
            depot.key(key, isPaste(key), isPaste(key) ? minecraft.keyboardHandler.getClipboard().strip() : "");
            return true;
        }
        if (!searching) {
            if (key==GLFW_KEY_ESCAPE) { onClose(); return true; }
            if (!pending && returning==0 && travel()==1 && carrying==null && !rotating && !bench.draggingSource())
                shortcut(key,modifiers);
            return true;
        }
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
