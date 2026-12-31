package com.sighs.universalarmory.client.wall;

import com.sighs.universalarmory.armory.*;
import com.sighs.universalarmory.gui.AttachmentWorkspace;
import com.sighs.universalarmory.gui.WorkspaceStats;
import com.tacz.guns.api.item.IGun;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.*;

final class PartRack {
    record Part(CompoundTag option, ItemStack model, String name, String bone) {
        boolean installed() { return option.getBoolean("Installed"); }
        boolean physical() { return !model.isEmpty() && ArmoryItemIdentity.kind(model)==ArmoryItemIdentity.Kind.ATTACHMENT; }
        boolean idle() { return option.getLong("Idle") > 0; }
        boolean transferable() { return !option.getList("Sources", Tag.TAG_COMPOUND).isEmpty(); }
        boolean usable() { return installed() || idle() || option.getBoolean("Craftable") || transferable(); }
        String status(boolean stored) {
            if (!stored) return installed() ? "当前配置" : "兼容";
            if (installed()) return bone == null ? "已装 · 拆下" : "当前配置";
            if (bone != null) return "应用方案";
            if (transferable()) return "选择来源";
            if (idle()) return "可安装";
            if (option.getBoolean("Craftable")) return "制作并安装";
            return option.getLong("Occupied") > 0 ? "占用中" : "不可用";
        }
    }
    static final int PER_PAGE = 12;
    private static final List<String> ORDER = List.of("STOCK", "SCOPE", "LASER", "EXTENDED_MAG", "GRIP", "MUZZLE");
    final Map<String, AttachmentWorkspace.Slot> slots = new LinkedHashMap<>();
    private final Map<String,ItemStack> bare = new HashMap<>();
    Draft.Drawing projection(ArmoryEntry entry, String key, Part part, ItemStack shown) {
        return Draft.difference(shown, part == null ? ItemStack.EMPTY : bare.computeIfAbsent(key, k -> sample(entry,k,null)));
    }
    final Map<String,List<AttachmentWorkspace.FittingGroup>> fittings = new HashMap<>();
    final List<AttachmentWorkspace.Leveled> perks = new ArrayList<>();
    private ItemStack external = ItemStack.EMPTY;
    private Part preview;
    ItemStack trial = ItemStack.EMPTY;
    List<WorkspaceStats.Reading> compared = List.of();
    long changed, hovered;

    int number(String key) {
        var slot = slots.get(key);
        if (slot == null) return 0;
        int n = ORDER.indexOf(slot.id());
        return n < 0 ? ORDER.size() + 1 + (int) slots.values().stream().takeWhile(s -> s != slot)
                .filter(s -> !ORDER.contains(s.id())).count() : n + 1;
    }
    void select(String name) {
        if (name.equals(tab)) return;
        tab = name;
        query = "";
        filter();
    }
    ItemStack sample(ArmoryEntry entry, String key, Part part) {
        var copy = entry.stack();
        if (slots.get(key) instanceof AttachmentWorkspace.Physical slot) {
            var api = IGun.getIGunOrNull(copy);
            if (api == null) return ItemStack.EMPTY;
            api.unloadAttachment(copy, slot.type());
            if (part != null) api.installAttachment(copy, part.model().copy());
            return copy;
        }
        if (part != null && slots.get(key) instanceof AttachmentWorkspace.Variant variant)
            return variant.preview(copy, part.option.getInt("Choice"));
        return ItemStack.EMPTY;
    }
    void preview(ArmoryEntry entry, Part part, ItemStack override) {
        if (part == preview && override == external) return;
        external = override;
        preview = part;
        hovered = System.nanoTime();
        trial = !override.isEmpty() ? override : part == null || part.installed() ? ItemStack.EMPTY : sample(entry, tab, part);
        compared = trial.isEmpty() ? List.of() : WorkspaceStats.readings(trial, entry.gunData());
    }
    final Map<String,List<Part>> groups = new LinkedHashMap<>();
    List<Part> visible = List.of();
    List<WorkspaceStats.Reading> stats = List.of();
    String tab = "", query = "";
    boolean available, starred;
    private final Set<String> favorites=new HashSet<>();
    boolean favorite(Part part) { return favorites.contains(part.option.getString("Id")); }
    void readStars() {
        favorites.clear();
        for (var item:com.sighs.universalarmory.favorite.Favorites.global().getFavorites()) {
            if (ArmoryItemIdentity.kind(item)==ArmoryItemIdentity.Kind.ATTACHMENT)
                favorites.add(String.valueOf(ArmoryItemIdentity.resourceId(item)));
        }
    }
    int page, loaded;

    void load(ArmoryEntry gun, CompoundTag snapshot, boolean reset) {
        var stack = gun.stack();
        stats = WorkspaceStats.readings(stack, gun.gunData());
        var igun = IGun.getIGunOrNull(stack);
        loaded = igun == null ? SbwProfile.read(stack).loaded() : igun.getCurrentAmmoCount(stack);
        int lastPage=reset?0:page;
        if (reset) { tab = query = ""; available = starred = false; }
        readStars();
        groups.clear();
        var options = new HashMap<String,CompoundTag>();
        if (snapshot != null) for (var item : snapshot.getList("AttachmentOptions", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag)item;
            options.put(tag.getString("Id"), tag);
        }
        slots.clear();
        fittings.clear();
        perks.clear();
        external = ItemStack.EMPTY;
        bare.clear();
        preview = null;
        trial = ItemStack.EMPTY;
        compared = List.of();
        var entries = new ArrayList<>(AttachmentWorkspace.of(stack).slots());
        entries.sort(Comparator.comparingInt(slot -> ORDER.contains(slot.id()) ? ORDER.indexOf(slot.id()) : ORDER.size()));
        for (var slot : entries) {
            if (slot instanceof AttachmentWorkspace.Leveled level) {
                perks.add(level);
                continue;
            }
            var parts = new ArrayList<Part>();
            if (slot instanceof AttachmentWorkspace.Physical physical) {
                var optionsForSlot = physical.fittings(stack);
                if (!optionsForSlot.isEmpty()) fittings.put(slot.label(), optionsForSlot);
                for (var model : TaczFittings.candidates(stack, physical.type())) {
                    var id = ArmoryItemIdentity.resourceId(model);
                    var tag = options.get(id.toString());
                    if (tag == null) {
                        if (snapshot != null) continue;
                        tag = new CompoundTag();
                        tag.putString("Id", id.toString());
                        tag.putBoolean("Installed", id.equals(physical.effective()));
                    }
                    parts.add(new Part(tag, model, com.sighs.universalarmory.util.PlainText.strip(model.getHoverName().getString()), null));
                }
            } else if (slot instanceof AttachmentWorkspace.Variant variant) {
                for (int choice : variant.choices()) {
                    var tag = new CompoundTag();
                    tag.putString("Sbw", slot.id());
                    tag.putInt("Choice", choice);
                    tag.putBoolean("Installed", choice == variant.selected());
                    tag.putLong("Idle", 1);
                    parts.add(new Part(tag, ItemStack.EMPTY, slot.label() + " · " + variant.name(choice), variant.bone(choice)));
                }
            }
            parts.sort(Comparator.comparingInt(p -> p.installed() ? 0 : p.usable() ? 1 : 2));
            if (!parts.isEmpty() || fittings.containsKey(slot.label())) {
                groups.put(slot.label(), parts);
                slots.put(slot.label(), slot);
            }
        }
        if (!groups.containsKey(tab)) tab = groups.keySet().stream().findFirst().orElse("");
        filter();
        page=Math.min(lastPage,pages()-1);
    }
    void filter() {
        String key = query.strip().toLowerCase(Locale.ROOT);
        visible = groups.getOrDefault(tab, List.of()).stream().filter(p -> !available || p.usable())
                .filter(p -> !starred || favorite(p))
                .filter(p -> (p.name() + " " + p.option().getString("Id")).toLowerCase(Locale.ROOT).contains(key)).toList();
        page = 0;
        changed = System.nanoTime();
    }
    int pages() { return Math.max(1, (visible.size() + PER_PAGE - 1) / PER_PAGE); }
    void turn(int step) {
        if (pages() <= 1) return;
        page = Math.floorMod(page + step, pages());
        changed = System.nanoTime();
    }
}
