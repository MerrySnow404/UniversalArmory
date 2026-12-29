package com.sighs.universalarmory.wall;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public record Wall(BlockPos origin, Direction face, int width, int height) {
    public Direction right() { return face.getCounterClockWise(); }
    public BlockPos cell(int x, int y) { return origin.relative(right(), x).above(y); }
    public Vec3 center() {
        return Vec3.atCenterOf(origin).lerp(Vec3.atCenterOf(cell(width - 1, height - 1)), .5)
                .relative(face, -.375);
    }
    public boolean supported() {
        return height == 2 && (width == 3 || width == 4) || height == 3 && (width == 4 || width == 5);
    }
    public List<BlockPos> cells() {
        List<BlockPos> cells = new ArrayList<>();
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) cells.add(cell(x, y));
        return cells;
    }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Origin", origin.asLong());
        tag.putInt("Side", face.get2DDataValue());
        tag.putInt("W", width);
        tag.putInt("H", height);
        return tag;
    }
    public static Wall read(CompoundTag tag) {
        return new Wall(BlockPos.of(tag.getLong("Origin")), Direction.from2DDataValue(tag.getInt("Side")),
                tag.getInt("W"), tag.getInt("H"));
    }
    public record Plan(Wall wall, String error, boolean first) {
        public boolean valid() { return error.isEmpty(); }
    }
    public static Wall start(Level level, ItemStack stack) {
        CompoundTag tag = stack.getTagElement("Anchor");
        return tag != null && level.dimension().location().toString().equals(tag.getString("Dimension")) ? read(tag) : null;
    }
    public static Plan plan(Player player, ItemStack stack, BlockPos support, Direction side) {
        Level level = player.level();
        Wall anchor = start(level, stack);
        Direction face = anchor == null ? side : anchor.face;
        if (face.getAxis().isVertical()) face = player.getDirection().getOpposite();
        BlockPos end = support.relative(face);
        BlockPos start = anchor == null ? end : anchor.origin;
        Direction right = face.getCounterClockWise();
        int dx = (end.getX() - start.getX()) * right.getStepX() + (end.getZ() - start.getZ()) * right.getStepZ();
        int dy = end.getY() - start.getY();
        Wall wall = new Wall(start.relative(right, Math.min(0, dx)).above(Math.min(0, dy)), face,
                Math.abs(dx) + 1, Math.abs(dy) + 1);
        String error = "";
        if (!player.mayBuild()) error = "无放置权限";
        else if (side != face || end.get(face.getAxis()) != start.get(face.getAxis())) error = "请选择同一竖直墙面";
        else if (anchor != null && !wall.supported()) error = "仅支持 3×2 / 4×2 / 4×3 / 5×3";
        else for (BlockPos pos : wall.cells()) {
            BlockPos back = pos.relative(face.getOpposite());
            if (!level.hasChunkAt(pos) || !level.hasChunkAt(back) || !level.isInWorldBounds(pos)
                    || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player, pos)
                    || !player.mayUseItemAt(pos, face, stack)) { error = "无法在此放置"; break; }
            if (!level.isEmptyBlock(pos) || !level.getBlockState(back).isFaceSturdy(level, back, face)
                    || !level.isUnobstructed(WallBlock.state(stack, face), pos, net.minecraft.world.phys.shapes.CollisionContext.empty())) {
                error = "有阻碍或墙面不完整"; break;
            }
            Vec3 target = Vec3.atCenterOf(back).relative(face, .499);
            if (player.getEyePosition().distanceTo(target) > player.getBlockReach()
                    || !level.clip(new ClipContext(player.getEyePosition(), target, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, player)).getBlockPos().equals(back)) { error = "超出触及范围或被遮挡"; break; }
        }
        return new Plan(wall, error, anchor == null);
    }
}
