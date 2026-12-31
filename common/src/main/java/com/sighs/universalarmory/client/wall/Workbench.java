package com.sighs.universalarmory.client.wall;

import com.sighs.universalarmory.armory.*;
import com.sighs.universalarmory.gui.AttachmentWorkspace;
import com.sighs.universalarmory.gui.PerkEditor;
import com.sighs.universalarmory.template.ArmoryTemplateService;
import com.sighs.universalarmory.template.GunTemplateCodecs;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.sighs.universalarmory.client.wall.Blueprint.*;

final class Workbench {
    enum Mode { PARTS, SOURCES, FITTINGS, PERKS, CODE }
    private final WallView v;
    private final PartRack rack;
    Mode mode = Mode.PARTS;
    boolean free;
    PartRack.Part pinned;
    private List<AttachmentWorkspace.Leveled> perks = List.of();
    private List<AttachmentWorkspace.FittingGroup> fittings = List.of();
    private List<PerkEditor.Choice> choices = List.of();
    private final List<Change> levels = new ArrayList<>();
    private record Change(String text, ItemStack stack) {}
    private int group, page, selected;
    private PartRack.Part transfer;
    private boolean pickingSource;
    boolean draggingSource() { return pickingSource && v.dragging(); }
    void release(boolean overGun) {
        boolean drop = draggingSource() && overGun && mode == Mode.SOURCES && selected >= 0;
        pickingSource = false;
        if (drop) move(sources.get(selected).getString("Location"));
    }
    private List<CompoundTag> sources = List.of();
    private ItemStack candidate = ItemStack.EMPTY;
    private String imported = "";
    private long changed;
    private String caption;
    private String status;
    private String tip;

    Workbench(WallView view) { v = view; rack = view.rack; }
    void load(boolean reset) {
        var oldMode = mode;
        int oldGroup = group;
        perks = rack.perks;
        free = false;
        pinned = null;
        if (!reset && oldMode == Mode.PERKS && !perks.isEmpty()) {
            show(Mode.PERKS);
            perkGroup(Math.min(oldGroup,perks.size()-1));
        } else show(Mode.PARTS);
    }
    void show(Mode next) {
        mode = next;
        pickingSource = false;
        v.message = "";
        group = page = 0;
        selected = -1;
        candidate = ItemStack.EMPTY;
        imported = "";
        pinned = transfer = null;
        v.searching = false;
        v.flying = null;
        v.hits.clear();
        changed = System.nanoTime();
        if (next == Mode.PERKS) perkGroup(0);
        if (next == Mode.FITTINGS) fittings = rack.fittings.getOrDefault(rack.tab, List.of());
    }
    boolean back() {
        if (mode != Mode.PARTS) { show(Mode.PARTS); return true; }
        if (free || pinned != null) { free = false; pinned = null; return true; }
        return false;
    }
    void slot(String key) {
        if (mode != Mode.PARTS) show(Mode.PARTS);
        pinned = null;
        rack.select(key);
        v.flying = null;
    }
    void choose(PartRack.Part part) {
        if (free || !v.stored()) {
            pinned = pinned == part ? null : part;
            return;
        }
        if (part.transferable() && !part.installed()) {
            show(Mode.SOURCES);
            transfer = part;
            sources = part.option().getList("Sources",Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
            return;
        }
        if (!part.usable()) { v.error(part.option().getString("Reason")); return; }
        if (part.installed() && part.bone() != null) return;
        v.operate(part.installed()?"uninstall":"install",part.option());
        if (v.pending) v.submitted = part;
    }
    private void move(String source) {
        var option = transfer.option().copy();
        if (!source.isEmpty()) {
            option.putString("Source",source);
            option.remove("Recipe");
            option.putBoolean("Craftable",false);
        }
        v.operate("install",option);
        if (v.pending) v.submitted = transfer;
    }
    PartRack.Part active(PartRack.Part hover) {
        if (mode == Mode.SOURCES) return transfer;
        if (mode != Mode.PARTS) return null;
        return hover == null ? pinned : hover;
    }
    ItemStack preview() { return candidate; }
    private void switchGroup(int index) {
        group = index;
        page = 0;
        selected = -1;
        candidate = ItemStack.EMPTY;
        changed = System.nanoTime();
    }
    private int pages() {
        return switch (mode) {
            case PERKS -> (choices.size()+8)/9;
            case SOURCES -> (sources.size()+2)/3;
            case FITTINGS -> (fittings.get(group).choices().size()+3)/4;
            default -> 1;
        };
    }
    void turn(int step) {
        if (mode == Mode.PARTS) { rack.turn(step); return; }
        if (pages() < 2) return;
        page = Math.floorMod(page+step,pages());
        selected = -1;
        candidate = ItemStack.EMPTY;
        changed = System.nanoTime();
    }
    private void action(Blueprint b, int x, int y, int width, String label, String help, boolean enabled, Runnable run) {
        boolean hot = b.hit(x-width*.5f,y-20,width,40,enabled?run:() -> {});
        if (hot) tip = help;
        b.bracket(x,y,width-6,36,hot && enabled?brass:guide);
        b.text(label,x,y,16,width-15,enabled?(hot?brass:chalk):guide);
    }
    private void tool(Blueprint b, Assembly a, int y, String icon, String help, boolean on, Runnable run) {
        boolean hot = b.hit(40,y-21,43,42,run);
        if (hot) a.hint(help);
        a.icon(icon,61,y,on||hot?brass:dimension);
        if (on) b.line(43,y-10,2,20,brass);
    }
    void tools(Blueprint b, Assembly a) {
        tool(b,a,226,"eye","单件试装",free,() -> {show(Mode.PARTS); free=!free;});
        if (!perks.isEmpty()) tool(b,a,281,"chip","武器模组",mode==Mode.PERKS,() -> show(mode==Mode.PERKS?Mode.PARTS:Mode.PERKS));
        if (rack.fittings.containsKey(rack.tab)) tool(b,a,336,"layers","转接座 / 变体",mode==Mode.FITTINGS,
                () -> show(mode==Mode.FITTINGS?Mode.PARTS:Mode.FITTINGS));
        tool(b,a,391,"code","改枪码",mode==Mode.CODE,() -> {
            if (mode==Mode.CODE) show(Mode.PARTS);
            else {
                var sample = pinned==null || pinned.installed()?ItemStack.EMPTY:rack.sample(v.focus,rack.tab,pinned);
                show(Mode.CODE);
                candidate = sample;
            }
        });
    }
    void draw(Blueprint b, Assembly a) {
        tip = caption = status = "";
        b.line(758,116,380*WallView.ease(changed,200),1,guide);
        b.left(switch(mode) {
            case SOURCES -> "转移来源";
            case FITTINGS -> rack.tab;
            case PERKS -> "武器模组";
            case CODE -> "改枪码";
            default -> "";
        },761,69,22,232,chalk);
        if (b.hit(1097,42,60,54,() -> show(Mode.PARTS))) tip="返回配件";
        a.icon("back",1127,69,dimension);
        switch(mode) {
            case SOURCES -> sources(b,a);
            case FITTINGS -> fittings(b);
            case PERKS -> perks(b);
            case CODE -> codes(b,a);
            default -> { }
        }
        if (pages()>1) {
            action(b,814,580,54,"<","上一页",true,() -> turn(-1));
            action(b,1085,580,54,">","下一页",true,() -> turn(1));
            b.text((page+1)+" / "+pages(),950,580,16,132,chalk);
        }
        b.line(755,609,390,1,guide);
        if (!tip.isBlank()) b.text(tip,950,647,16,385,brass);
        else {
            b.left(caption,759,647,17,251,chalk);
            b.text(status,1086,647,16,123,brass);
        }
    }
    private void sources(Blueprint b, Assembly a) {
        caption = transfer.name();
        status = "×"+sources.size();
        for (int i=page*3;i<Math.min(page*3+3,sources.size());i++) {
            int index=i, y=185+i%3*124;
            var source = sources.get(i);
            var stack = ItemStack.of(source.getCompound("Item"));
            boolean gun = source.getString("Kind").equals("gun");
            boolean stacked = gun && source.getLong("Count")!=1;
            boolean hot = b.hit(755,y-58,390,116,() -> {
                if (stacked) { selected=-1; v.notice("请先拆分来源枪械"); return; }
                selected=index;
                pickingSource=true;
            });
            if (hot || selected==i) {
                b.bracket(950,y,382,111,brass);
                caption = source.getString("Label");
                status = stacked?"需拆分":"×"+source.getLong("Count");
            }
            a.icon(source.getString("Location").startsWith("player")?"take":"box",781,y,dimension);
            if (gun) mini(b,stack,908,y,198,85);
            else b.item(stack,902,y,58);
            var list=source.getList("Attachments",Tag.TAG_COMPOUND);
            for (int j=0;j<list.size() && j<6;j++) {
                var node=list.getCompound(j);
                int x=1046+(j%3)*37, cy=y-19+38*(j/3);
                if (node.getBoolean("Target")) b.bracket(x,cy,34,32,brass);
                var part=ItemStack.of(node.getCompound("Item"));
                if (!b.model(part,x,cy,29,24,25,0,0)) b.item(part,x,cy,23);
            }
            b.line(761,y+60,380,1,guide);
        }
        action(b,857,518,159,"转移","从选中来源移至当前枪械",selected>=0,() -> move(sources.get(selected).getString("Location")));
        if (transfer.idle()) action(b,1053,518,155,"闲置","优先使用闲置份数",true,() -> move("auto"));
        else if (transfer.option().getBoolean("Craftable")) action(b,1053,518,155,"制作","消耗材料并安装",true,() -> move(""));
    }
    private void mini(Blueprint b, ItemStack stack, float x, float y, float width, float height) {
        var bounds = MountedModel.measure(stack,ItemStack.EMPTY);
        if (bounds.rackSize==null) return;
        float aspect = v.wall.width()*.6f/v.wall.height();
        float scale = Math.min(width/bounds.rackSize.x,height/(bounds.rackSize.y*aspect));
        b.pose.pushPose();
        try {
            b.align(x,y,Math.min(100,36+scale*bounds.rackSize.z*.5f));
            new MountedModel.RackFit(bounds.rackCenter,scale,0).draw(b.pose,b.buffers,stack);
        } finally { b.pose.popPose(); }
    }
    private void fittings(Blueprint b) {
        for (int i=0;i<fittings.size();i++) {
            int index=i;
            var set=fittings.get(i);
            action(b,853+i*183,156,163,set.label(),set.label(),true,() -> switchGroup(index));
            if (group==i) b.line(794+i*183,181,118,2,brass);
        }
        var set=fittings.get(group);
        var options=set.choices();
        for (int i=page*4;i<Math.min(options.size(),page*4+4);i++) {
            int index=i, y=225+(i%4)*74;
            var option=options.get(i);
            boolean hot=b.hit(758,y-35,388,70,() -> {
                selected=index;
                candidate=option.selected()?ItemStack.EMPTY:option.preview();
            });
            mini(b,option.preview(),849,y,161,58);
            b.text(set.name(option),1036,y,16,180,option.selected() || hot?brass:chalk);
            if (hot || selected==i) b.bracket(950,y,384,66,brass);
            if (option.selected()) status="当前 · "+set.name(option);
        }
        caption=selected<0?set.label():set.name(options.get(selected));
        applyButton(b,951,525);
    }

    private void perkGroup(int index) {
        switchGroup(index);
        var editor = new PerkEditor(perks.get(index), v.focus.stack(), ArmoryClientState.snapshot(), "");
        choices = editor.choices();
        levels.clear();
        editor.controls((label, stack) -> levels.add(new Change(label, stack)));
    }
    private String levelLabel(Change change, AttachmentWorkspace.Leveled slot) {
        if (slot.pick()==null || change.stack()==null) return change.text();
        int level=slot.pick().level();
        return switch (change.text()) {
            case "最低" -> "Lv.1";
            case "−" -> "Lv."+(level-1);
            case "+" -> "Lv."+(level+1);
            case "最高" -> "Lv."+Math.min(20,level+slot.state().free());
            default -> change.text();
        };
    }
    private void perks(Blueprint b) {
        for (int i=0; i<perks.size(); i++) {
            int index=i, x=819+130*i;
            var slot=perks.get(i);
            action(b,x,151,122,slot.type().label.replace("模组",""),slot.summary(),true,() -> perkGroup(index));
            if (i==group) b.line(x-41,173,82,2,brass);
        }
        var slot=perks.get(group);
        var state=slot.state();
        b.text(state.free()+" / "+state.total(),1021,69,16,116,brass);
        if (b.hit(963,43,116,48,() -> {})) tip="剩余升级点 / 总点数";
        caption=slot.summary();
        if (levels.size()==1) status="旧配置";
        for (int i=page*9; i<Math.min(choices.size(),page*9+9); i++) {
            var option=choices.get(i);
            int x=820+i%3*130, y=222+i%9/3*90, index=i;
            boolean hot=b.hit(x-61,y-43,122,86,() -> {
                selected=index;
                candidate=option.selected()?ItemStack.EMPTY:option.preview();
            });
            if (hot || selected==index || option.selected())
                b.bracket(x,y,102,77,hot || selected==index?brass:dimension);
            if (option.selected()) new Assembly(b).icon("check",x+40,y+27,brass);
            b.item(option.icon(),x,y,hot?68:56);
            if (hot || selected==i && status.isEmpty()) {
                caption=option.name();
                status=option.status();
            }
        }
        int start=951-(levels.size()-1)*39;
        for (int i=0;i<levels.size();i++) {
            var change=levels.get(i);
            action(b,start+i*78,470,76,change.text(),change.text(),change.stack()!=null,() -> {
                selected=-1;
                candidate=change.stack();
            });
        }
        if (!candidate.isEmpty() && selected<0) {
            var change = levels.stream().filter(row -> row.stack()==candidate).findFirst();
            status=change.map(row -> "→ " + levelLabel(row,slot)).orElse("");
        }
        applyButton(b,950,524);
    }
    private ItemStack shown() {
        if (!candidate.isEmpty()) return candidate;
        if (pinned!=null && !pinned.installed()) {
            var sample=rack.sample(v.focus,rack.tab,pinned);
            if (!sample.isEmpty()) return sample;
        }
        return v.focus.stack();
    }
    void copy() {
        try {
            String text=GunTemplateCodecs.share().exportCode(shown(),v.focus.name());
            Minecraft.getInstance().keyboardHandler.setClipboard(text);
            v.notice("改枪码已复制");
        } catch (IllegalArgumentException | IllegalStateException bad) { v.notice("无法导出此配置"); }
    }
    void paste() {
        if (v.pending) return;
        if (mode == Mode.CODE) { imported=""; candidate=ItemStack.EMPTY; }
        String text=Minecraft.getInstance().keyboardHandler.getClipboard().strip();
        if (text.isEmpty() || text.length()>65536) { v.notice("无效的改枪码长度"); return; }
        try {
            var codec=GunTemplateCodecs.armory();
            var original=v.focus==null?ItemStack.EMPTY:v.focus.stack();
            var template=original.isEmpty()?codec.importCode(text):codec.importCode(text,original);
            if (v.focus!=null && !Objects.equals(template.getGunId(),v.focus.resourceId())) {
                v.notice("型号不同，请在枪架页导入");
                return;
            }
            var next=ArmoryItemIdentity.isSuperbWarfareGun(original)?ArmoryTemplateService.previewOn(original,template)
                    :codec.createPreviewStack(template,original);
            if (next.isEmpty() || ArmoryItemIdentity.kind(next)!=ArmoryItemIdentity.Kind.GUN ||
                    !original.isEmpty() && original.getItem()!=next.getItem()) throw new IllegalArgumentException();
            if (v.focus==null) {
                v.inspect(new ArmoryEntry(ArmoryItemIdentity.key(next),next,BigInteger.ZERO,List.of(),ArmoryEntry.Origin.IMPORT,-1),5);
                return;
            }
            show(Mode.CODE);
            imported=text;
            candidate=next;
        } catch (RuntimeException bad) { v.notice("改枪码无效或不兼容"); }
    }
    private void applyButton(Blueprint b,int x,int y) {
        boolean ready=v.stored() && !candidate.isEmpty() && !v.pending;
        action(b,x,y,155,v.stored()?"应用":"只读",v.stored()?"应用到库存枪械":"请从库存选择实物",ready,() -> {
            try {
                String text=imported.isEmpty()?GunTemplateCodecs.share().exportCode(candidate,v.focus.name()):imported;
                v.applyCode(text);
            } catch (IllegalArgumentException | IllegalStateException bad) { v.notice("配置无法应用"); }
        });
    }
    private void codes(Blueprint b, Assembly a) {
        ItemStack stack=shown();
        mini(b,stack,950,270,353,149);
        b.bracket(950,270,387,194,guide);
        b.text(candidate.isEmpty()?"当前配置":imported.isEmpty()?"单件试装":"导入预览",950,403,18,330,dimension);
        action(b,843,470,161,"复制","Ctrl+C",true,this::copy);
        action(b,1057,470,161,"粘贴","Ctrl+V",true,this::paste);
        applyButton(b,950,539);
        caption=String.valueOf(v.focus.resourceId());
        var entry=new ArmoryEntry(ArmoryItemIdentity.key(stack),stack,BigInteger.ZERO,List.of(),ArmoryEntry.Origin.IMPORT,-1);
        status="×"+entry.attachmentCount();
        if (b.hit(1034,50,45,42,() -> v.favorite(entry))) tip="收藏此配置";
        a.icon("star",1056,70,com.sighs.universalarmory.favorite.Favorites.global().containsFavorite(stack)?brass:dimension);
    }
}
