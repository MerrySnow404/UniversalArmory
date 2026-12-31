package com.sighs.universalarmory.client.wall;

import com.sighs.universalarmory.armory.*;
import com.sighs.universalarmory.armory.ArmoryItemIdentity.Kind;
import com.sighs.universalarmory.favorite.Favorites;
import com.sighs.universalarmory.favorite.RecentViews;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.item.ItemStack;

import java.math.BigInteger;
import java.util.*;

import static com.sighs.universalarmory.client.wall.Blueprint.*;

final class Depot {
    private static final Kind[] KINDS = {null, Kind.GUN, Kind.AMMO, Kind.ATTACHMENT, Kind.PERK, Kind.OTHER};
    private static final String[] ICONS = {"grid", "gun", "bullet", "ADS", "chip", "box"};
    private static final String[] LABELS = {"全部", "枪械", "弹药", "配件", "模组", "其他"};
    private static final String[] SORTS = {"名称", "ID", "数量", "配件数", "伤害", "射速", "重量", "最近"};
    private static final String[] FIELDS = {"搜索", "来源", "口径", "数量", "伤害", "射速", "重量"};
    private final WallView v;
    private final String[] values = new String[FIELDS.length];
    private int kind, ownership, modified, locked;
    private ArmoryQuery.Sort order;
    private boolean descending, starred;
    private String type;
    private int field;
    boolean panel;
    private List<Integer> confirm;
    private CompoundTag stacks;
    private String[] previous;
    private int oldOwnership, oldModified, oldLocked;
    private boolean oldStarred;
    Depot(WallView view) { v = view; reset(); }
    void reset() {
        applied = null;
        Arrays.fill(values, "");
        kind = v.bag || v.row>=2 ? 0 : 1;
        ownership = modified = locked = 0;
        field = -1;
        order = v.row == 3 ? ArmoryQuery.Sort.RECENT : ArmoryQuery.Sort.ID;
        descending = starred = panel = false;
        type = "";
        confirm = null;
    }
    boolean editing() { return field >= 0; }
    void type(char ch) {
        if (!Character.isISOControl(ch) && values[field].length() < 80) values[field] += ch;
    }
    void key(int key, boolean paste, String clipboard) {
        if (key == 259 && !values[field].isEmpty()) values[field] = values[field].substring(0, values[field].length()-1);
        if (paste) values[field] = clipboard.substring(0, Math.min(80, clipboard.length())).strip();
        if (key == 256) field = -1;
        if (key == 257 || key == 335) apply();
    }
    boolean back() {
        if (confirm != null) { confirm = null; return true; }
        if (editing()) { field = -1; return true; }
        if (panel) {
            System.arraycopy(previous, 0, values, 0, values.length);
            ownership = oldOwnership; modified = oldModified; locked = oldLocked; starred = oldStarred;
            panel = false;
            return true;
        }
        return false;
    }
    boolean starred() { return starred; }
    void show(int input) {
        v.hits.clear();
        previous = values.clone();
        oldOwnership = ownership; oldModified = modified; oldLocked = locked; oldStarred = starred;
        field = input;
        panel = true;
        v.message = "";
    }
    private CompoundTag applied;
    void configure(CompoundTag data) {
        if (applied != null) data.merge(applied);
        data.putString("Source", switch (v.row) { case 1 -> "CATALOGUE"; case 2 -> "FAVORITE"; case 3 -> "RECENT"; default -> "INVENTORY"; });
        if (v.row > 1) {
            ListTag list = new ListTag();
            for (var stack : v.row == 2 ? Favorites.global().getFavorites() : RecentViews.items()) list.add(stack.save(new CompoundTag()));
            data.put("Previews", list);
        }
        if (data.getBoolean("FavoriteOnly")) {
            var list = new ListTag();
            for (var stack : Favorites.global().getFavorites()) {
                list.add(StringTag.valueOf(ArmoryItemIdentity.key(stack)));
                list.add(StringTag.valueOf(ArmoryItemIdentity.resourceKey(stack)));
            }
            data.put("FavoriteKeys", list);
        }
    }
    private static void strings(CompoundTag tag, String key, String value) {
        var list = new ListTag();
        for (String s : value.split("[,，]")) if (!s.isBlank()) list.add(StringTag.valueOf(s.strip()));
        tag.put(key, list);
    }
    private CompoundTag options() {
        var tag = ArmoryQueryCodec.encode(kind == 0 ? ArmoryQuery.Filter.all() : ArmoryQuery.Filter.forKind(KINDS[kind]), order, descending, 96);
        if (!v.compatible.isEmpty()) tag.putString("AttachmentId",String.valueOf(ArmoryItemIdentity.resourceId(v.compatible)));
        tag.putString("Search", values[0]);
        tag.putBoolean("FavoriteOnly", starred);
        tag.putString("Ownership", ArmoryQuery.Ownership.values()[ownership].name());
        tag.putString("Attachments", ArmoryQuery.Attachments.values()[modified].name());
        tag.putString("Locked", ArmoryQuery.Toggle.values()[locked].name());
        strings(tag, "Namespaces", values[1]);
        strings(tag, "AmmoIds", kind == 2 && !type.isEmpty() ? type : values[2]);
        if (kind != 2) strings(tag, "Types", type);
        for (int i=3; i<values.length; i++) {
            if (values[i].isBlank()) continue;
            String[] pair = values[i].strip().split("~", -1);
            if (pair.length > 2) throw new IllegalArgumentException();
            String low = pair[0].strip(), high = pair[pair.length-1].strip();
            if (i == 3) {
                if (!low.isEmpty()) tag.putString("MinimumQuantity", new BigInteger(low).toString());
                if (!high.isEmpty()) tag.putString("MaximumQuantity", new BigInteger(high).toString());
            } else {
                String key = i == 4 ? "Damage" : i == 5 ? "Rpm" : "Weight";
                if (!low.isEmpty()) tag.putDouble(key+"Minimum", Double.parseDouble(low));
                if (!high.isEmpty()) tag.putDouble(key+"Maximum", Double.parseDouble(high));
            }
        }
        ArmoryQueryCodec.decode(tag);
        return tag;
    }
    void apply() {
        if (v.pending) return;
        v.message = "";
        try { applied = options(); }
        catch (IllegalArgumentException failure) { v.notice("范围格式：10~50"); return; }
        panel = false;
        field = -1;
        v.restart();
    }
    private boolean hot(Blueprint b, float x, float y, float width, String name, Runnable run) {
        boolean over = b.hit(x-width/2,y-22,width,44,run);
        if (over) b.hint(name, "");
        return over;
    }
    void tool(Blueprint b, Assembly pen, String symbol, int x, int y, boolean active, String name, Runnable run) {
        boolean over = hot(b,x,y,59,name,run);
        pen.icon(symbol,x,y,active || over ? brass : dimension);
        if (active) b.line(x-14,y+19,28,2,brass);
    }
    void sidebar(Blueprint b, String source, int count, List<Integer> slots) {
        Assembly pen = new Assembly(b);

        b.text(source,116,65,21,145,chalk);
        b.text("/ " + count,116,96,16,140,brass);
        v.batch.tools(b,pen);
        if (v.batch.active) return;
        if (!v.compatible.isEmpty()) {
            var part=v.compatible;
            boolean over=hot(b,116,167,130,part.getHoverName().getString(),() -> v.lookup(part,1-v.row));
            if (!b.model(part,116,167,94,58,56,v.spin(19,over),10)) b.item(part,116,167,58);
            for (int i=0;i<2;i++) {
                int sourceIndex=i, x=82+i*67;
                String label=i==0?"库存":"图鉴";
                boolean active=hot(b,x,248,63,"兼容枪械 · "+label,() -> v.lookup(part,sourceIndex));
                b.text(label,x,248,17,61,active || i==v.row?brass:dimension);
                if (i==v.row) b.line(x-20,267,40,2,brass);
            }
        } else for (int i=0; i<KINDS.length; i++) {
            int index = i;
            tool(b,pen,ICONS[i],82+i%2*67,146+i/2*55,kind==i,LABELS[i],() -> {
                kind=index; type="";
                modified=locked=0;
                Arrays.fill(values,2,values.length,"");
                apply();
            });
        }
        b.line(55,291,122,1,guide);
        tool(b,pen,"find",82,324,!values[0].isBlank(),"搜索",() -> show(0));
        if (slots == null) {
            tool(b,pen,"filter",149,324,starred || ownership+modified+locked>0 || !type.isEmpty() || Arrays.stream(values).skip(1).anyMatch(s -> !s.isBlank()),"筛选",() -> show(-1));
            tool(b,pen,"sort",82,381,false,"排序 · "+SORTS[order.ordinal()],() -> {
                order=ArmoryQuery.Sort.values()[(order.ordinal()+1)%SORTS.length]; apply();
            });
            tool(b,pen,descending?"down":"up",149,381,false,descending?"降序":"升序",() -> {descending=!descending; apply();});
            b.text(SORTS[order.ordinal()],116,414,14,125,dimension);
            if (kind!=0 && !v.stockTypes.isEmpty()) {
                boolean over=hot(b,116,459,126,"类别 · "+(type.isEmpty()?"全部":type),() -> {
                    int next=v.stockTypes.indexOf(type)+1;
                    type=next<v.stockTypes.size()?v.stockTypes.get(next):""; apply();
                });
                b.text(type.isEmpty()?"<  全部  >":type,116,459,16,120,over?brass:chalk);
            }
        } else {
            tool(b,pen,"clear",149,324,false,"重置",() -> {reset();apply();});
            boolean over=hot(b,116,410,135,"存入全部 · 当前筛选",() -> prepare(slots,true));
            b.bracket(116,410,125,47,over?brass:guide);
            pen.icon("take",88,410,over?brass:chalk);
            b.text("×"+count,139,410,17,61,brass);
        }

    }
    private void input(Blueprint b,int i,int x,int y,int width) {
        boolean over=hot(b,x+width*.5f,y,width,FIELDS[i],() -> field=i);
        int c=over||field==i?brass:dimension;
        b.left(FIELDS[i],x,y,16,61,c);
        b.line(x+68,y+19,width-68,1,c);
        String value=values[i]+(field==i?"_":"");
        if (value.isEmpty() && i>=3) value="~";
        b.left(value,x+73,y,18,width-84,chalk);
    }
    void choice(Blueprint b,String label,int x,int y,boolean selected,Runnable run) {
        boolean over=hot(b,x,y,172,label,run);
        b.bracket(x,y,162,41,selected||over?brass:guide);
        b.text(label,x,y,16,145,over?brass:chalk);
    }
    void settings(Blueprint b) {
        b.line(95,135,1010,1,guide);
        new Assembly(b).icon("find",102,196,brass);
        if (!v.bag) new Assembly(b).icon("filter",102,265,dimension);
        input(b,0,147,196,900);
        if (!v.bag) {
            input(b,1,147,265,405); input(b,2,644,265,405);
            for (int i=3; i<7; i++) input(b,i,147+(i-3)%2*497,339+(i-3)/2*69,405);
            choice(b,new String[]{"收集状态","已收集","未收集"}[ownership],220,480,ownership!=0,() -> ownership=(ownership+1)%3);
            choice(b,new String[]{"装配状态","裸枪","已改装"}[modified],470,480,modified!=0,() -> modified=(modified+1)%3);
            choice(b,new String[]{"锁定状态","已锁定","未锁定"}[locked],720,480,locked!=0,() -> locked=(locked+1)%3);
            choice(b,"仅收藏",970,480,starred,() -> starred=!starred);
        }
        choice(b,"重置",242,590,false,() -> {reset();apply();});
        choice(b,"应用",958,590,true,this::apply);
        b.text(!v.message.isBlank()?v.message:field<0?"":field>=3?"10~50   /   10~   /   ~50":field==0?"名称  /  ID  /  类型  /  口径":"ID  /  ,",600,590,16,400,dimension);
    }
    List<Integer> bag() {
        var slots=new ArrayList<Integer>();
        var items=Minecraft.getInstance().player.getInventory().items;
        String term=applied==null?"":applied.getString("Search").strip().toLowerCase(Locale.ROOT);
        for (int i=0;i<items.size();i++) {
            var stack=items.get(i);
            if (stack.isEmpty() || kind!=0 && ArmoryItemIdentity.kind(stack)!=KINDS[kind]) continue;
            if (!term.isEmpty() && !(stack.getHoverName().getString()+" "+ArmoryItemIdentity.resourceId(stack)+" "+ArmoryItemIdentity.kind(stack)).toLowerCase(Locale.ROOT).contains(term)) continue;
            slots.add(i);
        }
        return slots;
    }
    void prepare(List<Integer> slots, boolean bulk) {
        if (slots.isEmpty() || v.pending) return;
        confirm=List.copyOf(slots);
        stacks=new CompoundTag();
        stacks.putIntArray("Slots",slots.stream().mapToInt(i->i).toArray());
        boolean pooled=false;
        for (int i:slots) {
            var stack=Minecraft.getInstance().player.getInventory().items.get(i);
            stacks.putInt("Stack"+i,stack.save(new CompoundTag()).hashCode());
            pooled|=ArmoryItemIdentity.kind(stack)==Kind.ATTACHMENT;
        }
        stacks.putBoolean("Pool",pooled);
        if (!pooled && !bulk) commit();
    }
    void commit() {
        if (v.pending || confirm==null) return;
        v.batch.deposit();
        v.send("deposit-stacks",stacks);
        v.hits.clear();
        confirm=null;
    }
    boolean special(Blueprint b) {
        if (panel) { settings(b); return true; }
        if (confirm==null) return false;
        b.text("入库   ×"+confirm.size()+" 组",600,268,27,580,chalk);
        String scope=v.batch.active?"所选整组":"当前筛选 · 包含快捷栏";
        b.text(scope+(stacks.getBoolean("Pool")?" · 配件进入解锁池，不能取回散件":""),600,335,18,640,brass);
        choice(b,"取消",463,424,false,() -> confirm=null);
        choice(b,"确认入库",737,424,true,this::commit);
        return true;
    }
    boolean modal() {return panel || confirm!=null;}
}
