package com.sighs.universalarmory.client.wall;

import com.sighs.universalarmory.armory.ArmoryEntry;
import com.sighs.universalarmory.armory.ArmoryItemIdentity;
import com.sighs.universalarmory.favorite.FavoriteStackCodec;
import com.sighs.universalarmory.favorite.Favorites;
import com.sighs.universalarmory.favorite.RecentViews;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.sighs.universalarmory.client.wall.Blueprint.*;

final class Batch {
    record Cell(ArmoryEntry entry, int slot, ItemStack item) {
        String key() { return entry == null ? "bag:" + slot : entry.key(); }
    }
    private enum Action { TAKE, REMOVE, CLEAR }
    private final WallView v;
    private final Map<String,Cell> selected = new LinkedHashMap<>();
    private final List<Cell> visible = new ArrayList<>();
    private Action confirm;
    private boolean submitting;
    boolean active;
    Cell hovered;
    long changed;

    Batch(WallView view) { v=view; }
    void frame() { visible.clear(); hovered=null; }
    boolean grid() { return v.focus==null && v.order==null && (v.row>=0 || v.bag); }
    boolean modal() { return confirm!=null; }
    boolean register(Cell cell,boolean hot) {
        if (hot) hovered=cell;
        if (!grid()) return false;
        visible.add(cell);
        return selected.containsKey(cell.key());
    }
    void click(Cell cell,Runnable normal) {
        if (!grid() || !active && !Screen.hasShiftDown()) { normal.run(); return; }
        if (!active) start();
        if (selected.remove(cell.key())==null) selected.put(cell.key(),cell);
        changed=System.nanoTime();
    }
    void start() {
        active=true;
        v.hits.clear();
        v.message="";
        changed=System.nanoTime();
    }
    void all() {
        if (!active) start();
        for (var cell:visible) selected.putIfAbsent(cell.key(),cell);
        changed=System.nanoTime();
    }
    void exit() {
        selected.clear();
        active=false;
        confirm=null;
        v.hits.clear();
    }
    boolean back() {
        if (confirm!=null) { confirm=null; v.hits.clear(); return true; }
        if (!active) return false;
        exit();
        return true;
    }
    void response(boolean ok) {
        if (submitting && ok) exit();
        submitting=false;
    }
    private boolean empty() {
        if (!selected.isEmpty()) return false;
        v.notice("请先选择条目");
        return true;
    }
    void star(boolean remove) {
        if (empty() || v.bag) return;
        var repo=Favorites.global();
        var data=new LinkedHashMap<String,String>();
        for (var stack:repo.getFavorites()) FavoriteStackCodec.encode(stack).ifPresent(s -> data.put(ArmoryItemIdentity.key(stack),s));
        int before=data.size();
        for (var cell:selected.values()) {
            if (remove) data.remove(cell.key());
            else FavoriteStackCodec.encode(cell.item()).ifPresent(s -> data.putIfAbsent(cell.key(),s));
        }
        int count=Math.abs(data.size()-before);
        if (count==0) { v.notice("收藏未变化"); return; }
        repo.replaceFavorites(data.values());
        v.notice((remove?"已取消收藏  ":"已收藏  ")+count+" / "+selected.size());
        finishLocal();
    }
    private void finishLocal() {
        exit();
        invalidateFavorites();
        v.refresh();
    }
    void delete() {
        if (v.row!=3) return;
        if (!active && hovered!=null) { start(); selected.put(hovered.key(),hovered); }
        if (!empty()) ask(Action.REMOVE);
    }
    void transfer() {
        if (empty()) return;
        if (v.bag) {
            var items=Minecraft.getInstance().player.getInventory().items;
            for (var cell:selected.values()) if (!ItemStack.matches(cell.item(),items.get(cell.slot()))) {
                v.notice("背包已变化，请重新选择"); exit(); return;
            }
            v.depot.prepare(selected.values().stream().map(Cell::slot).toList(),true);
        } else if (v.row==0) {
            if (selected.size()>36) { v.notice("每批最多取 36 项"); return; }
            if (selected.values().stream().anyMatch(c -> c.entry().inventoryIds().isEmpty() || c.entry().kind()==ArmoryItemIdentity.Kind.ATTACHMENT)) {
                v.notice("请取消选择解锁池配件"); return;
            }
            ask(Action.TAKE);
        }
    }
    private void ask(Action action) {
        if (action==Action.CLEAR && RecentViews.items().isEmpty()) { v.notice("暂无记录"); return; }
        confirm=action;
        v.message="";
        v.hits.clear();
        changed=System.nanoTime();
    }
    void submit() {
        if (confirm==null || v.pending) return;
        if (confirm==Action.TAKE) {
            var list=new ListTag();
            for (var cell:selected.values()) {
                var tag=new CompoundTag();
                tag.putString("Id",cell.entry().inventoryIds().get(0));
                tag.putString("Key",cell.key());
                list.add(tag);
            }
            var op=new CompoundTag();
            op.put("Selected",list);
            submitting=true;
            v.send("withdraw-selected",op);
            confirm=null;
            v.hits.clear();
            return;
        }
        if (confirm==Action.CLEAR) RecentViews.clear(); else RecentViews.removeKeys(selected.keySet());
        v.notice(confirm==Action.CLEAR?"已清空浏览记录":"已移除记录  ×"+selected.size());
        finishLocal();
    }
    void deposit() { submitting=active; }
    void dialog(Blueprint b) {
        boolean clear=confirm==Action.CLEAR, take=confirm==Action.TAKE;
        float t=WallView.ease(changed,185);
        b.line(600-240*t,301,480*t,1,guide);
        b.text((clear?"清空全部记录":take?"取出":"移除记录")+"   ×"+(clear?RecentViews.items().size():selected.size()),600,260,27,580,chalk);
        b.text(clear?"所有类别 · 不受筛选限制":take?"每项取一件 · 空间不足整批取消":"仅移除记录 · 不影响库存与收藏",600,338,18,640,brass);
        v.depot.choice(b,"取消",463,424,false,this::back);
        v.depot.choice(b,"确认",737,424,true,this::submit);
    }
    void tools(Blueprint b,Assembly pen) {
        var d=v.depot;
        boolean recent=v.row==3;
        if (!active) {
            d.tool(b,pen,"multi",82,510,false,"多选   /   M  ·  Shift + 点击",this::start);
            if (recent) d.tool(b,pen,"trash",149,510,false,"清空全部记录",() -> ask(Action.CLEAR));
            else if (!v.bag) d.tool(b,pen,"code",149,510,false,"粘贴改枪码   /   Ctrl + V",v.bench::paste);
            d.tool(b,pen,"back",116,558,false,"归位   /   Esc",v::back);
            return;
        }
        b.text("× "+selected.size(),116,151,24,125,brass);
        float span=56*WallView.ease(changed,160);
        b.line(116-span,180,span*2,2,brass);
        d.tool(b,pen,"multi",82,224,true,"全选本页   /   Ctrl + A",this::all);
        d.tool(b,pen,"clear",149,224,false,"清空选择",selected::clear);
        if (!v.bag) {
            d.tool(b,pen,"star",82,294,false,"加入收藏   /   F",() -> star(false));
            d.tool(b,pen,"unstar",149,294,false,"取消收藏   /   Shift + F",() -> star(true));
        }
        if (v.bag || v.row==0) d.tool(b,pen,"take",116,375,false,v.bag?"存入所选组   /   Enter":"各取一件   /   Enter",this::transfer);
        if (recent) d.tool(b,pen,"trash",116,375,false,"移除所选记录   /   Del",this::delete);
        d.tool(b,pen,"back",116,558,false,"退出多选   /   Esc",v::back);
    }
}
