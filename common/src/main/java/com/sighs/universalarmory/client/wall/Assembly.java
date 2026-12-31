package com.sighs.universalarmory.client.wall;

import com.mojang.math.Axis;
import com.sighs.universalarmory.favorite.Favorites;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

import java.util.Locale;

import static com.sighs.universalarmory.client.wall.Blueprint.*;
import static com.sighs.universalarmory.client.wall.WallView.ease;

final class Assembly {
    private final Blueprint b;
    private final WallView v;
    private final PartRack rack;
    private final float aspect, distance;
    private final ItemStack host;
    private String hint = "";
    private float open;
    private PartRack.Part hovered;

    Assembly(Blueprint board) {
        b = board;
        v = b.view;
        rack = v.rack;
        host = v.focus == null ? ItemStack.EMPTY : v.focus.stack();
        aspect = v.wall.width() * .6f / v.wall.height();
        distance = (float)v.eye().distanceTo(v.wall.center()) * 1200 / v.wall.width();
    }
    void draw() {
        open = v.returning == 0 ? ease(v.transition, 380) : 1 - ease(v.returning, 320);
        float settle = v.returning == 0 ? ease(v.transition + 130_000_000, 250) : open;
        b.line(728, 28, 1.3f, 665 * open, dimension);
        b.line(28, 113, 1144 * open, 1, guide);
        if (open > .25f) {
            header();
            v.bench.tools(b,this);
            if (v.bench.mode == Workbench.Mode.PARTS) grid();
            else v.bench.draw(b,this);
        }
        if (v.carrying != null) hovered = v.carrying;
        if (v.flying != null && ease(v.flight, 350) == 1) v.flying = null;
        hovered = v.bench.active(hovered);
        rack.preview(v.focus, v.flying == null && v.returning == 0 ? hovered : null, v.bench.preview());
        if (open > .25f) {
            readings();
            if (v.bench.mode == Workbench.Mode.PARTS || !hint.isEmpty()) caption();
        }
        weapon(settle);
        if (hovered != null && (v.carrying != null && v.dragging() || v.bench.draggingSource()))
            part(hovered, v.pointerX(), v.pointerY(), 0, 85, 320);
    }
    void hint(String value) { hint = value; }
    private void action(String icon, int x, String tip, boolean selected, Runnable run) {
        boolean hot = b.hit(x-22, 42, 44, 52, run);
        if (hot) hint = tip;
        icon(icon, x, 69, hot || selected ? brass : chalk);
    }
    private void header() {
        String name = v.focus.name();
        String code = name.replaceFirst("[ 　]+(?:卡宾枪|突击步枪|冲锋枪|手枪|步枪|狙击步枪|霰弹枪|Assault Rifle|Carbine|Pistol|SMG|Rifle)$", "");
        if (code.length() > 16 && v.focus.resourceId() != null) code = v.focus.resourceId().getPath().replace('_',' ').toUpperCase(Locale.ROOT);
        b.left(code, 58, 69, 35, 161, chalk);
        if (b.hit(55, 42, 164, 52, () -> {})) hint = name + "  ×" + v.focus.quantity();
        boolean pinned = Favorites.global().containsFavorite(host);
        action("star", 238, pinned ? "取消收藏" : "收藏", pinned, () -> v.favorite(v.focus));
        b.line(271, 51, 1, 35, guide);
        String round = v.focus.ammoId().replaceFirst("^.*:", "").replace("x", "×");
        round = switch (round) {
            case "556×45" -> "5.56×45";
            case "545×39" -> "5.45×39";
            case "762×39" -> "7.62×39";
            case "762×51" -> "7.62×51";
            case "45acp" -> ".45 ACP";
            default -> round;
        };
        b.text(round, 365, 69, 19, 154, dimension);
        if (b.hit(280, 42, 268, 52, () -> Order.ammo(v))) hint = v.focus.ammoId() + "   /   ×" + v.ammoStock;
        boolean make = b.hit(40, 469, 74, 67, () -> v.openOrder(v.focus));
        if (make) hint = "制作同款";
        icon("craft",75,501,make?brass:dimension);
        icon("bullet", 460, 69, brass);
        String capacity = rack.stats.stream().filter(s -> s.symbol().equals("CAPACITY")).findFirst().map(s -> " / " + format(s.value())).orElse("");
        b.text(rack.loaded + capacity, 515, 69, 19, 80, chalk);
        if (v.stored()) {
            action("plus", 578, "补弹", true, () -> v.operate("reload", null));
            action("take", 632, "取下", false, v::take);
        }
        b.line(604, 51, 1, 35, guide);
        action("back", 683, "归位", false, v::back);
        if (v.bench.mode != Workbench.Mode.PARTS) return;
        if (v.searching || !rack.query.isEmpty()) {
            boolean hot = b.hit(754, 43, 205, 50, () -> v.searching = true);
            b.left(rack.query + (v.searching ? "_" : ""), 760, 69, 17, 194, chalk);
            b.line(755, 90, 205, 1, v.searching || hot ? brass : dimension);
            action("clear", 982, "清除搜索", false, () -> { rack.query = ""; rack.filter(); });
        } else if (!rack.tab.isEmpty()) {
            badge(770, 69, rack.number(rack.tab), true, false);
            b.left(rack.tab, 802, 69, 22, 120, chalk);
            b.left("×" + rack.visible.size(), 938, 69, 17, 92, dimension);
        }
        action("star",1032,rack.starred?"显示全部配件":"仅收藏配件",rack.starred,() -> {
            rack.starred=!rack.starred;
            rack.filter();
        });
        action("find", 1080, "搜索名称 / ID   /   Ctrl + F", v.searching, () -> v.searching = true);
        if (v.stored()) action("filter", 1134, rack.available ? "仅可用 · 点击看全部" : "仅看可用", rack.available,
                () -> { rack.available = !rack.available; rack.filter(); });
    }
    private void grid() {
        float reveal = ease(rack.changed, 220);
        for (int i=0; i<=3; i++) for (int j=0; j<=4; j++) cross(755+130*i, 138+107*j, 4, guide);
        if (rack.visible.isEmpty()) b.text(rack.groups.isEmpty() ? "无改装位" : "无匹配配件", 950, 348, 18, 340, dimension);
        for (int i=0; i<PartRack.PER_PAGE; i++) {
            int index = rack.page * PartRack.PER_PAGE + i;
            if (index >= rack.visible.size()) break;
            var item = rack.visible.get(index);
            int x = 820 + (i%3)*130, y = 191 + (i/3)*107;
            boolean tools=item.physical() && v.carrying==null;
            boolean star=tools && b.hit(x-62,y-51,32,31,() -> v.favoritePart(item));
            boolean gun=tools && b.hit(x+24,y-51,39,31,() -> v.lookup(item.model(),1));
            boolean hot = b.hit(x-63, y-52, 126, 104, () -> v.pick(item, x, y)) && v.carrying == null;
            if (hot) hovered = v.hotPart = item;
            if (tools && (hot || rack.favorite(item))) icon("star",x-44,y-35,star||rack.favorite(item)?brass:dimension);
            if (tools && hot) icon("gun",x+42,y-35,gun?brass:dimension);
            if (star) hint=rack.favorite(item)?"取消配件收藏  /  F":"收藏配件  /  F";
            if (gun) hint="兼容枪械  /  G 图鉴  ·  Shift + G 库存";
            float angle = v.spin(i, hot) + 28;
            float size = (81 + 13 * v.lift(i, hot)) * (.75f + .25f*reveal);
            if (hot || item.installed() || item == v.bench.pinned) b.bracket(x, y, 111, 87, brass);
            if (item.installed()) icon("check", x+35, y+34, brass);
            boolean wire = !item.installed() && !hot && (reveal < .52f || !item.idle());
            if (wire) {
                var draft = Draft.part(item, host);
                if (draft.texture() != null) draft.draw(b,x,y,size,aspect,3,dimension);
                else b.text("—", x, y, 16, 50, guide);
            } else if (!part(item, x, y, angle, size, 60)) b.text("—", x, y, 16, 50, dimension);
        }
        if (rack.pages() > 1) {
            boolean prev = b.hit(855,569,48,34,() -> rack.turn(-1));
            boolean next = b.hit(997,569,48,34,() -> rack.turn(1));
            b.text("<", 879, 586, 19, 25, prev ? brass : dimension);
            b.text((rack.page+1) + " / " + rack.pages(),950,586,16,89,chalk);
            b.text(">", 1021, 586, 19, 25, next ? brass : dimension);
        }
    }
    private boolean part(PartRack.Part item, float x, float y, float yaw, float size, float z) {
        b.pose.pushPose();
        try {
            b.align(x,y,z);
            if (item.bone() != null) {
                b.pose.mulPose(Axis.YP.rotationDegrees(yaw));
                return com.sighs.universalarmory.apricity.element.SbwPartElement.renderMounted(v.focus.resourceId(), item.bone(),
                        b.pose,b.buffers,size/Math.max(1,aspect));
            }
            return MountedModel.draw(b.pose,b.buffers,item.model(),size,Math.min(66,size*.8f)/aspect,yaw,0,host);
        } finally { b.pose.popPose(); }
    }
    private void caption() {
        b.line(755,609,390,1,guide);
        cross(755,609,4,dimension); cross(1145,609,4,dimension);
        if (!hint.isEmpty()) { b.text(hint,950,647,17,380,brass); return; }
        var item = hovered;
        if (item == null) item = rack.visible.stream().filter(PartRack.Part::installed).findFirst().orElse(null);
        if (item == null) return;
        if (item.installed() || !item.usable() && v.stored()) icon(item.installed() ? "check" : "lock",774,647,brass);
        b.left(item.name(),800,647,19,214,chalk);
        b.text(v.bench.free || v.bench.pinned==item ? "试装" : item.status(v.stored()),1083,647,16,120,item.usable()?dimension:brass);
    }
    private static String format(double value) {
        return String.format(Locale.ROOT,"%.2f", value).replaceFirst("\\.?0+$", "");
    }
    private void readings() {
        if (rack.stats.isEmpty()) return;
        float width = 634f / rack.stats.size();
        for (int y : new int[]{552,657}) {
            b.line(60,y,634,1,guide); cross(60,y,4,dimension); cross(694,y,4,dimension);
        }
        for (int i=0; i<rack.stats.size(); i++) {
            var reading = rack.stats.get(i);
            float x = 60 + (i+.5f)*width;
            b.line(x-width/2,552,1,105,guide);
            if (!Double.isFinite(reading.value())) continue;
            boolean hot = b.hit(x-width/2,552,width,105,() -> {});
            double change = 0;
            for (var test : rack.compared) if (test.symbol().equals(reading.symbol())) change = test.value()-reading.value();
            if (Math.abs(change) < .005 || !Double.isFinite(change)) change = 0;
            if (hot) hint = reading.label() + "  " + format(reading.value()) + switch (reading.symbol()) {
                case "RPM" -> " RPM"; case "ADS" -> " s"; case "CAPACITY" -> " 发"; case "ZOOM" -> " ×"; default -> "";
            };
            int color = hot || change != 0 ? brass : dimension;
            icon(reading.symbol(),x,578,color);
            b.text(format(reading.value()), x,614,18,width-10,chalk);
            if (change != 0) b.text((change>0?"+":"")+format(change),x,541,14,width-8,brass);
            double fill = (reading.value()+change*ease(rack.hovered,180))/reading.scale();
            for (int j=0; j<14; j++) b.line(x+(j-6.5f)*4.5f,636,2,6,j<fill*14 ? color : guide);
        }
        b.line(694,552,1,105,guide);
    }
    private void weapon(float settle) {
        v.yaw += (v.targetYaw - v.yaw) * .2f;
        v.pitch += (v.targetPitch - v.pitch) * .2f;
        v.zoom += (v.targetZoom - v.zoom) * .2f;
        var shown = rack.trial.isEmpty() ? host : rack.trial;
        var base = MountedModel.measure(host, ItemStack.EMPTY);
        var bounds = MountedModel.measure(shown, ItemStack.EMPTY);
        if (bounds.rackSize == null || base.rackSize == null) return;
        float yaw = (float)Math.toRadians(v.yaw * open - 9*(1-open));
        float pitch = (float)Math.toRadians(v.pitch * open);
        float cx = Mth.lerp(open, v.fromX, 378), cy = Mth.lerp(open, v.fromY, 316);
        var size = bounds.rackSize;
        float side = size.x*Math.abs(Mth.sin(yaw)) + size.z*Math.abs(Mth.cos(yaw));
        float tall = size.y*Math.abs(Mth.cos(pitch)) + side*Math.abs(Mth.sin(pitch));
        float deep = size.y*Math.abs(Mth.sin(pitch)) + side*Math.abs(Mth.cos(pitch));
        float fit = Math.min(566/base.rackSize.x, 206/(base.rackSize.y*aspect))*v.zoom;
        fit = Math.min(fit, Math.min(633/(size.x + deep*.54f), 312/(tall*aspect + deep*.27f)));
        float scale = Mth.lerp(open, MountedModel.rackFit(host, 1, aspect, WallView.HEIGHT-30).scale(), fit);
        float z = 36 + deep*scale*.5f;
        var center = bounds.rackCenter;
        float half = Math.min(314, size.x*scale*.5f);
        if (settle > 0) {
            for (float x=60; x<694; x+=18) b.line(x,cy,10,1,guide);
            for (int i=-1; i<=1; i+=2) {
                float x = cx + i*half;
                for (float y=cy+10; y<497; y+=12) b.line(x,y,1,6,guide);
                stroke(x-5,510,x+5,498,1.4f,dimension);
                stroke(x,504,x-10*i,500,1,dimension);
                stroke(x,504,x-10*i,508,1,dimension);
            }
            b.line(cx-half,504,half*2,1,guide);
            arc(cx,cy,131,26,154,guide); arc(cx,cy,131,208,332,guide);
            for (int i=30; i<=150; i+=5) {
                float a = i*Mth.DEG_TO_RAD, x = Mth.cos(a), y = Mth.sin(a), r = i%15 == 0 ? 122 : 127;
                stroke(cx+131*x,cy+131*y,cx+r*x,cy+r*y,1,guide);
            }
        }
        b.pose.pushPose();
        try {
            b.align(cx,cy,z);
            b.pose.mulPose(Axis.XP.rotation(pitch));
            b.pose.mulPose(Axis.YP.rotation(yaw));
            b.pose.scale(scale,scale,scale);
            b.pose.translate(-center.x,-center.y,-center.z);
            MountedModel.render(b.pose,b.buffers,shown,ItemStack.EMPTY);
        } finally { b.pose.popPose(); }
        if (settle <= 0) return;
        boolean standard = rack.slots.keySet().stream().noneMatch(k -> rack.number(k)>6);
        int count = rack.slots.size(), top = (count+1)/2, i=0;
        for (String key : rack.slots.keySet()) {
            boolean active = key.equals(rack.tab);
            int number = rack.number(key);
            var installed = rack.groups.get(key).stream().filter(PartRack.Part::installed).findFirst().orElse(null);
            var choice = active && !rack.trial.isEmpty() ? hovered : installed;
            var overlay = rack.projection(v.focus, key, choice, active ? shown : host);
            boolean measured = overlay.span()>0 && overlay.width() < size.x*.64f && overlay.height()<size.y*1.3f;
            var anchor = measured ? overlay.center() : v.anchors.computeIfAbsent(key, k -> anchor(k, base));
            var p = anchor.sub(center,new Vector3f()).mul(scale).rotateY(yaw).rotateX(pitch);
            float q = 1 / (1 - p.z/distance);
            float ax = 600+(cx-600+p.x)*q, ay = 360+(cy-360-p.y*aspect)*q;
            boolean upper = i<top;
            float bx = 67 + (upper ? (i+.5f)/top : (i-top+.5f)/(count-top))*620;
            float by = upper ? 165 : 460;
            if (standard) {
                bx = switch(number) {case 1 -> 99; case 2 -> 283; case 3 -> 578; case 4 -> 260; case 5 -> 485; default -> 651;};
                by = number<=3 ? 165 : 460;
            }
            i++;
            float radius = measured ? Mth.clamp(overlay.span()*scale/2,18,47) : 21;
            Runnable select = () -> v.bench.slot(key);
            boolean badgeHot = b.hit(bx-24,by-23,48,46,select);
            boolean modelHot = b.hit(ax-radius,ay-radius,2*radius,2*radius,select);
            boolean hot = badgeHot || modelHot;
            int ink = v.turning() ? guide : active || hot ? brass : dimension;
            float progress = active ? Math.min(settle, ease(rack.changed,180)) : settle;
            if (!v.turning() && active && measured && Math.abs(Mth.sin(yaw)) < .22 && Mth.cos(yaw)>0 && Math.abs(pitch)<.2 && open==1) {
                float layer = z+deep*scale*.55f+8;
                float factor = 1-layer/distance;
                overlay.draw(b,600+(ax-600)*factor,360+(ay-360)*factor,
                        Math.max(overlay.width(),overlay.height()*aspect)*scale*q*factor,aspect,layer,brass);
            }
            float elbow = by + Math.signum(ay-by)*Math.min(38, Math.abs(ay-by)*.5f);
            float end = bx + Math.signum(ax-bx)*Math.min(40, Math.abs(ax-bx));
            float t = Math.min(1,progress*2);
            stroke(ax,ay,ax,Mth.lerp(t,ay,elbow),1.2f,ink);
            if (progress>.5f) {
                float r = Math.min(1,(progress-.5f)*3);
                stroke(ax,elbow,Mth.lerp(r,ax,end),Mth.lerp(r,elbow,by),1.2f,ink);
                if (progress>.83f) stroke(end,by,bx,by,1.2f,ink);
            }
            if (progress>.8f) {
                badge(bx,by,number,active,hot);
                if (hot && !v.turning()) b.text(key,bx,by+(by<310 ? -30 : 29),15,112,brass);
            }
            if (active && v.flying != null) {
                float u = ease(v.flight, v.flying.installed()?300:350);
                float flight = v.flying.installed()?1-u:u;
                if (u==1) v.flying=null;
                else part(v.flying,Mth.lerp(flight,v.partX,ax),Mth.lerp(flight,v.partY,ay)-58*Mth.sin(flight*Mth.PI),0,82,320);
            }
        }
    }
    private Vector3f anchor(String key, MountedModel.Bounds bounds) {
        var n = rack.number(key);
        if (rack.slots.get(key) instanceof com.sighs.universalarmory.gui.AttachmentWorkspace.Physical) {
            var candidates = rack.groups.get(key);
            var sample = candidates.stream().filter(p -> !p.installed()).findFirst().orElse(null);
            if (sample != null) {
                var bare = rack.sample(v.focus,key,null);
                var difference = Draft.difference(rack.sample(v.focus,key,sample),bare);
                if (difference.span()>0 && difference.width()<bounds.rackSize.x*.64f) return difference.center();
            }
        }
        float x = switch(n) { case 1 -> -.36f; case 2 -> -.08f; case 3 -> .24f; case 4 -> -.03f; case 5 -> .16f; case 6 -> .48f; default -> 0; };
        float y = switch(n) { case 2 -> .38f; case 4 -> -.33f; case 5 -> -.08f; default -> .16f; };
        return new Vector3f(x,y,0).mul(bounds.rackSize).add(bounds.rackCenter);
    }
    private void stroke(float x,float y,float u,float w,float thickness,int color) {
        float length = (float)Math.hypot(u-x,w-y);
        if (length<.1f) return;
        b.pose.pushPose();
        b.pose.translate(x,y,0);
        b.pose.mulPose(Axis.ZP.rotation((float)Math.atan2(w-y,u-x)));
        b.quad(WHITE,0,-thickness/2,length,thickness,color,2.35f);
        b.pose.popPose();
    }
    private void arc(float x,float y,float radius,int a,int end,int color) {
        int step = radius>25 ? 6 : 15;
        for (int i=a; i<end; i+=step) {
            float u = i*Mth.DEG_TO_RAD, w = Math.min(end,i+step)*Mth.DEG_TO_RAD;
            stroke(x+radius*Mth.cos(u),y+radius*Mth.sin(u),x+radius*Mth.cos(w),y+radius*Mth.sin(w),1.25f,color);
        }
    }
    private void cross(float x,float y,float s,int color) {
        b.line(x-s,y,2*s,1,color); b.line(x,y-s,1,2*s,color);
    }
    private void badge(float x,float y,int number,boolean selected,boolean hot) {
        int ink = selected || hot ? brass : dimension;
        for (int i=-15;i<=15;i++) {
            float dx = Mth.sqrt(246-i*i);
            b.quad(WHITE,x-dx,y+i,2*dx,1.1f,selected ? brass : steel,2.5f);
        }
        arc(x,y,16,0,360,ink);
        b.label((number<10?"0":"")+number,x,y,14,24,selected ? steel : chalk,3,false);
    }
    private void path(float x,float y,int c,int... coords) {
        for (int i=2; i<coords.length; i+=2) stroke(x+coords[i-2],y+coords[i-1],x+coords[i],y+coords[i+1],1.8f,c);
    }
    void icon(String key,float x,float y,int c) {
        switch (key) {
            case "eye" -> {path(x,y,c,-14,0,-7,-7,0,-9,7,-7,14,0,7,7,0,9,-7,7,-14,0);arc(x,y,4,0,360,c);}
            case "layers" -> {path(x,y,c,-13,-6,0,-12,13,-6,0,0,-13,-6);for (int dy : new int[]{0,6}) path(x,y+dy,c,-13,0,0,6,13,0);}
            case "code" -> {path(x,y,c,-7,-7,-14,0,-7,7);path(x,y,c,7,-7,14,0,7,7);path(x,y,c,4,-11,-4,11);}
            case "grid" -> {for (int i : new int[]{-11,2}) for (int j : new int[]{-11,2}) path(x+i,y+j,c,0,0,9,0,9,9,0,9,0,0);}
            case "gun" -> {path(x,y,c,-16,-3,10,-3,10,1,-8,1,-16,6,-16,-3);path(x,y,c,-4,1,-6,9,0,9,1,2,5,8,8,7,6,1);path(x,y,c,10,-1,17,-1);path(x,y,c,-5,-4,-4,-8,3,-8,4,-4);}
            case "chip" -> {path(x,y,c,-8,-8,8,-8,8,8,-8,8,-8,-8);for(int i=-5;i<=5;i+=5)for(int j:new int[]{-1,1}){path(x,y,c,i,8*j,i,13*j);path(x,y,c,8*j,i,13*j,i);}}
            case "box" -> {path(x,y,c,-12,-6,0,-12,12,-6,12,7,0,13,-12,7,-12,-6,0,0,12,-6);path(x,y,c,0,0,0,13);}
            case "sort" -> {for(int i=0;i<3;i++) path(x,y,c,-11,-8+i*8,12-i*6,-8+i*8);}
            case "up","down" -> {int j=key.equals("up")?1:-1;path(x,y,c,0,12*j,0,-12*j);path(x,y,c,-8,-4*j,0,-12*j,8,-4*j);}
            case "craft" -> {path(x,y,c,-12,10,2,-4,-5,-11,2,-13,13,-2,9,2,5,-2,-9,13,-12,10);}
            case "star" -> path(x,y,c,0,-13,4,-4,14,-4,6,2,9,12,0,6,-9,12,-6,2,-14,-4,-4,-4,0,-13);
            case "unstar" -> { icon("star",x,y,c); path(x,y,c,-14,14,14,-14); }
            case "multi" -> { path(x,y,c,9,3,9,11,-12,11,-12,-10,2,-10); path(x,y,c,-7,-2,0,5,14,-10); }
            case "trash" -> { path(x,y,c,-13,-8,13,-8); path(x,y,c,-4,-9,-4,-13,4,-13,4,-9); path(x,y,c,-9,-6,-7,12,7,12,9,-6); path(x,y,c,-3,-3,-3,7); path(x,y,c,3,-3,3,7); }
            case "bullet" -> {path(x,y,c,-4,11,-4,-3,-3,-5,-3,-8,0,-13,3,-8,3,-5,4,-3,4,11,-4,11);path(x,y,c,-4,7,4,7);}
            case "plus" -> {path(x,y,c,-9,0,9,0);path(x,y,c,0,-9,0,9);}
            case "take" -> {path(x,y,c,-11,2,-11,10,11,10,11,2);path(x,y,c,0,-13,0,5);path(x,y,c,-7,-2,0,5,7,-2);}
            case "back" -> {path(x,y,c,-4,-11,-12,-3,-4,5);path(x,y,c,-12,-3,7,-3,11,1,11,7,7,11,-3,11);}
            case "find","ZOOM" -> {arc(x-3,y-3,8,0,360,c);path(x,y,c,3,3,11,11);}
            case "filter" -> path(x,y,c,-12,-10,12,-10,3,0,3,9,-3,12,-3,0,-12,-10);
            case "clear" -> {path(x,y,c,-8,-8,8,8);path(x,y,c,-8,8,8,-8);}
            case "check" -> path(x,y,c,-8,0,-2,6,9,-6);
            case "lock" -> {path(x,y,c,-9,-1,9,-1,9,11,-9,11,-9,-1);path(x,y,c,-6,-1,-6,-7,-3,-11,3,-11,6,-7,6,-1);}
            case "PITCH" -> {path(x,y,c,0,-12,0,12);path(x,y,c,-6,-6,0,-12,6,-6);path(x,y,c,-6,6,0,12,6,6);}
            case "YAW" -> {path(x,y,c,-12,0,12,0);path(x,y,c,-6,-6,-12,0,-6,6);path(x,y,c,6,-6,12,0,6,6);}
            case "ADS","SPREAD" -> {arc(x,y,10,0,360,c);cross(x,y,14,c);}
            case "WEIGHT" -> {arc(x,y-8,4,0,360,c);path(x,y,c,-8,-4,8,-4,12,11,-12,11,-8,-4);}
            case "DAMAGE" -> path(x,y,c,-4,-13,8,-13,1,-2,10,-2,-6,14,-2,3,-10,3,-4,-13);
            case "CAPACITY" -> {path(x,y,c,-9,-12,6,-12,7,-1,12,9,-3,13,-8,1,-9,-12);path(x,y,c,-4,-8,-3,1,0,8);path(x,y,c,1,-8,2,0,5,7);}
            case "RPM" -> {for (int i=-1;i<=1;i++) path(x+i*8,y,c,-5,-9,2,0,-5,9);}
        }
    }
}
