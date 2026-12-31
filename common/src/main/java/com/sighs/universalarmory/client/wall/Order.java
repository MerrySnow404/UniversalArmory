package com.sighs.universalarmory.client.wall;

import com.sighs.universalarmory.armory.*;
import com.sighs.universalarmory.armory.ArmoryItemIdentity.Kind;
import com.sighs.universalarmory.template.GunTemplateCodecs;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.crafting.GunSmithTableRecipe;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import static com.sighs.universalarmory.client.wall.Blueprint.*;

final class Order {
    private record Input(ItemStack[] choices, int count) {}
    private final WallView view;
    final ArmoryEntry item;
    private final List<Recipe<?>> recipes;
    private final List<Input> inputs = new ArrayList<>();
    private final long start = System.nanoTime();
    private int batches = 1, recipe, sheet, yieldCount = 1;
    private String hint = "";
    long[] missing;

    Order(WallView view, ArmoryEntry item) {
        this.view = view;
        this.item = item;
        recipes = item.kind() == Kind.OTHER ? List.of() : ArmoryRecipeQueries.forItem(Minecraft.getInstance().level, item.stack());
    }
    static void ammo(WallView view) {
        var entry = view.focus;
        var id = ResourceLocation.tryParse(entry.ammoId());
        if (id == null) { view.notice("无独立弹药"); return; }
        var stack = ArmoryItemIdentity.isSuperbWarfareGun(entry.stack()) ? SbwProfile.read(entry.stack()).ammo()
                : AmmoItemBuilder.create().setId(id).setCount(1).build();
        if (stack.isEmpty()) { view.notice("无独立弹药"); return; }
        view.openOrder(new ArmoryEntry(ArmoryItemIdentity.key(stack),stack,BigInteger.ZERO,List.of(),ArmoryEntry.Origin.CATALOGUE,-1));
    }
    private CompoundTag operation() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Batches",batches);
        if (recipes.isEmpty()) tag.putString("CatalogueKey",ArmoryNetwork.resourceKey(item));
        else tag.putString("Recipe", recipes.get(recipe).getId().toString());
        return tag;
    }
    void quote() {
        inputs.clear();
        missing = null;
        if (!recipes.isEmpty()) {
            var selected = recipes.get(recipe);
            yieldCount = selected.getResultItem(Minecraft.getInstance().level.registryAccess()).getCount();
            if (selected instanceof GunSmithTableRecipe gun) {
                gun.getInputs().forEach(in -> inputs.add(new Input(in.getIngredient().getItems(), in.getCount())));
            } else selected.getIngredients().stream().filter(in -> !in.isEmpty()).forEach(in -> inputs.add(new Input(in.getItems(),1)));
        }
        view.message="";
        view.quote(operation());
    }
    private void craft() {
        if (view.pending) return;
        var op = operation();
        if (item.kind()==Kind.GUN && item.origin()!=ArmoryEntry.Origin.CATALOGUE) {
            try { op.putString("Code", GunTemplateCodecs.share().exportCode(item.stack(),item.name())); }
            catch (IllegalArgumentException | IllegalStateException bad) {view.notice(bad.getMessage());return;}
        }
        view.send("craft",op);
    }
    private void supply() {
        CompoundTag op = new CompoundTag();
        op.putString("Ammo",item.ammoId());
        op.putInt("Amount",64);
        view.send("supply-ammo",op);
    }
    private void change(int step) {
        int next = Mth.clamp(batches + step,1,64);
        if (view.pending || next==batches) return;
        batches=next;
        quote();
    }
    private void recipe(int step) {
        if (view.pending) return;
        recipe=Math.floorMod(recipe+step,recipes.size());
        sheet=0;
        quote();
    }
    void scroll(int step) {
        if (view.pointerY()>475) change(-step);
        else if (inputs.size()>6) sheet=Math.floorMod(sheet+step,(inputs.size()+5)/6);
    }
    private void button(Blueprint b,int x,int y,int width,String text,String tip,Runnable action) {
        boolean over=b.hit(x-width/2f,y-23,width,46,action);
        if (over) hint=tip;
        b.bracket(x,y,width-6,42,over?brass:guide);
        b.text(text,x,y,18,width-17,over?brass:chalk);
    }
    private void materials(Blueprint b) {
        if (recipes.size()>1) {
            button(b,720,108,51,"<","上一配方",() -> recipe(-1));
            button(b,1100,108,51,">","下一配方",() -> recipe(1));
        }
        b.text(recipes.isEmpty() ? ArmoryClientState.creative() && item.kind()!=Kind.OTHER ? "图鉴直取" : "无配方"
                : "配方   "+(recipe+1)+" / "+recipes.size(),910,108,19,285,dimension);
        for (int i=0;i<6 && sheet*6+i<inputs.size();i++) {
            int index=sheet*6+i;
            var material=inputs.get(index);
            int x=741+i%3*163, y=221+i/3*153;
            long lack=missing!=null && index<missing.length?missing[index]:0;
            var icons=material.choices();
            ItemStack icon=icons.length==0?ItemStack.EMPTY:icons[(int)((System.currentTimeMillis()/1300)%icons.length)];
            boolean hot=b.hit(x-68,y-60,136,132,() -> {});
            if (hot) hint=(icon.isEmpty()?"?":icon.getHoverName().getString())+(lack>0?"   /   缺 "+lack:"");
            b.bracket(x,y,126,111,hot?brass:guide);
            if (!icon.isEmpty()) b.item(icon,x,y-8,hot?73:64);
            b.text("×"+(long)batches*material.count()+(lack>0?"  -"+lack:""),x,y+46,16,119,lack>0?brass:chalk);
        }
        if (inputs.size()>6) {
            int pages=(inputs.size()+5)/6;
            button(b,761,466,48,"<","上一组材料",() -> sheet=Math.floorMod(sheet-1,pages));
            button(b,1052,466,48,">","下一组材料",() -> sheet=(sheet+1)%pages);
            b.text((sheet+1)+" / "+pages,906,466,16,130,dimension);
        }
        if (recipes.isEmpty() && !ArmoryClientState.creative() || item.kind()==Kind.OTHER) return;
        button(b,731,538,56,"-","减少批数",() -> change(-1));
        b.text(batches+" 批",837,538,19,127,chalk);
        button(b,939,538,56,"+","增加批数",() -> change(1));
        button(b,1066,538,134,"制作",item.kind()==Kind.GUN && item.origin()!=ArmoryEntry.Origin.CATALOGUE?"保留配置 · 另需配件":"制作并入库",this::craft);
    }
    void draw(Blueprint b) {
        hint="";
        var stack=item.stack();
        float t=WallView.ease(start,230);
        b.line(609,55,1,523*t,guide);
        b.line(54,594,1092*t,1,dimension);
        b.left(item.name(),79,109,24,472,chalk);
        if (item.kind()!=Kind.GUN) {
            boolean pinned=com.sighs.universalarmory.favorite.Favorites.global().containsFavorite(stack);
            boolean hot=b.hit(540,83,55,52,() -> view.favorite(item));
            new Assembly(b).icon("star",567,109,hot || pinned?brass:dimension);
            if (hot) hint=pinned?"取消收藏":"收藏";
        }
        b.bracket(328,308,492,263,guide);
        for(int x=87;x<574;x+=19) b.line(x,307,9,1,guide);
        for(int y=182;y<438;y+=19) b.line(328,y,1,9,guide);
        for(int x=96;x<570;x+=12) b.line(x,439,1,x%60==0?10:4,guide);
        b.line(96,439,465,1,guide);
        float size=.82f+t*.18f;
        if (item.kind()==Kind.GUN) {
            var bounds=MountedModel.measure(stack,ItemStack.EMPTY);
            if (bounds.rackSize!=null) {
                float aspect=view.wall.width()*.6f/view.wall.height();
                float scale=Math.min(444/bounds.rackSize.x,205/(bounds.rackSize.y*aspect));
                b.pose.pushPose();
                try {
                    b.align(328,306,72);
                    new MountedModel.RackFit(bounds.rackCenter,scale*size,0).draw(b.pose,b.buffers,stack);
                } finally {b.pose.popPose();}
            }
        } else if (item.kind()!=Kind.ATTACHMENT || !b.model(stack,328,306,254*size,160*size,129,view.spin(18,Math.abs(view.pointerX()-328)<215 && Math.abs(view.pointerY()-306)<123),10)) {
            b.item(stack,328,306,146*size);
        }
        String quantity=item.kind()==Kind.AMMO?view.ammoStock:item.quantity().toString();
        b.left((item.kind()==Kind.ATTACHMENT?"解锁":"库存")+"  ×"+quantity,82,538,19,160,dimension);
        if (item.kind()==Kind.ATTACHMENT) {
            new Assembly(b).icon("gun",270,538,dimension);
            button(b,367,538,122,"库存","可装此件的库存枪   /   Shift + G",() -> view.lookup(stack,0));
            button(b,507,538,122,"图鉴","可装此件的图鉴枪   /   G",() -> view.lookup(stack,1));
        }
        if (item.kind()==Kind.AMMO) button(b,468,538,155,"领取 64","最多领取 64 发",this::supply);
        if (item.origin()==ArmoryEntry.Origin.INVENTORY && !item.inventoryIds().isEmpty() && item.kind()!=Kind.GUN && item.kind()!=Kind.ATTACHMENT) {
            button(b,308,538,121,"取一件","取出 1 件",() -> view.withdraw(item,1));
            if (stack.getMaxStackSize()>1) button(b,308,478,121,"取整组","最多 ×"+stack.getMaxStackSize(),() -> view.withdraw(item,stack.getMaxStackSize()));
        }
        materials(b);
        button(b,1073,640,130,"归位","返回",view::back);
        if (!view.message.isBlank()) hint=view.message;
        if (hint.isEmpty()) hint=view.pending?"…":recipes.isEmpty()?item.resourceId().toString():"×"+yieldCount*batches+"    /    "+recipes.get(recipe).getId();
        b.left(hint,76,640,17,850,view.message.isBlank()?dimension:view.failed?0xff8779:brass);
    }
}
