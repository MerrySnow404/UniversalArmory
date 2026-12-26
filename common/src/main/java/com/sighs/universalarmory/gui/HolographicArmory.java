package com.sighs.universalarmory.gui;

import com.sighs.apricityui.event.MouseEvent;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.layout.Position;
import com.sighs.apricityui.world.WorldWindow;
import com.sighs.universalarmory.block.ArmoryBlock;
import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

public final class HolographicArmory extends ArmoryScreen {
    private static HolographicArmory active;
    private final ArmoryBlockEntity emitter;
    private final WorldWindow window;
    private boolean releasingCursor;
    private long viewportVersion = -1;
    public static final double PANEL_BOTTOM = 1.04;

    public static WorldWindow projectionFor(ArmoryBlockEntity entity) {
        return active != null && active.emitter == entity ? active.window : null;
    }

    private HolographicArmory(ArmoryBlockEntity emitter) {
        this.minecraft = Minecraft.getInstance();
        this.emitter = emitter;
        window = new WorldWindow(TEMPLATE, Vec3.atCenterOf(emitter.getBlockPos()), 10);
        window.setFacing(true);
        window.setMaxDisplayDistance(10);
        window.setDisplayPrecision("full");
        placePanel();
    }

    private void placePanel() {
        viewportVersion = window.document.getViewportVersion();
        float scale = Math.min(4.8f / window.getWidth(), 2.7f / window.getHeight());
        window.setScale(scale);
        window.setPosition(Vec3.atBottomCenterOf(emitter.getBlockPos()).add(0, PANEL_BOTTOM + window.getHeight() * scale / 2, 0));
    }

    public static void project(ArmoryBlockEntity emitter) {
        active = new HolographicArmory(emitter);
        WorldWindow.addWindow(active.window);
        active.tick();
    }

    public static void closeProjection() {
        if (active != null) active.onClose();
    }

    public static void replaceActive() {
        if (active != null) active.dispose(false);
    }

    public static void tickProjection() {
        if (active == null) return;
        var mc = Minecraft.getInstance();
        var source = active.emitter;
        if (mc.level == null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.level != source.getLevel() || source.isRemoved() || !active.window.document.isActive()
                || mc.player.distanceToSqr(Vec3.atCenterOf(source.getBlockPos())) > 64
                || mc.screen != null && mc.screen != active) {
            active.dispose(mc.getConnection() != null);
        } else {
            if (active.viewportVersion != active.window.document.getViewportVersion()) active.placePanel();
            if (mc.screen == null) active.tick();
        }
    }

    @Override public Document getLinkedDocument() { return window.document; }

    @Override protected void bindControls() {
        super.bindControls();
        var doc = window.document;
        boolean creative = ((ArmoryBlock) emitter.getBlockState().getBlock()).isCreative();
        doc.body.setAttribute("class", "t15-mecha-theme ua-app ua-hologram" + (creative ? " ua-infinite" : ""));
        doc.getElementById("projection-input").addEventListener("click", event -> toggleCursor());
        placePanel();
    }

    private void toggleCursor() {
        releasingCursor = minecraft.screen == this;
        try {
            minecraft.setScreen(releasingCursor ? null : this);
            window.document.getElementById("projection-input").setTextContent(releasingCursor ? "鼠标模式" : "准星模式");
        } finally {
            releasingCursor = false;
        }
    }

    // In cursor mode the Screen only captures input. WorldWindow still owns the sole DOM and draw pass.
    @Override protected void init() { }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }

    private boolean dispatch(String type, double x, double y, int button, double scroll) {
        var point = window.getRealPos(new Position(x, y));
        if (point == null) return false;
        var event = new MouseEvent(type, point, button);
        event.deltaY = event.scrollDelta = -scroll * 50;
        MouseEvent.tiggerEvent(event, window.document);
        return true;
    }

    @Override public boolean mouseClicked(double x, double y, int button) { return dispatch("mousedown", x, y, button, 0); }
    @Override public boolean mouseReleased(double x, double y, int button) { return dispatch("mouseup", x, y, button, 0); }
    @Override public boolean mouseScrolled(double x, double y, double delta) { return dispatch("wheel", x, y, 0, delta); }

    @Override public void onClose() { dispose(true); }
    @Override public void removed() {
        if (!releasingCursor) detach(minecraft.getConnection() != null);
    }

    private void dispose(boolean notifyServer) {
        detach(notifyServer);
        if (minecraft.screen == this) minecraft.setScreen(null);
    }

    private void detach(boolean notifyServer) {
        if (active != this) return;
        active = null;
        endSession(notifyServer);
        if (WorldWindow.windows.contains(window)) WorldWindow.removeWindow(window);
    }
}
