package com.sighs.universalarmory.wall;

import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

public final class WallItem extends BlockItem {
    public WallItem(WallBlock block) { super(block, new Properties().stacksTo(1)); }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("wall.tip"));
    }
    @Override public InteractionResult place(net.minecraft.world.item.context.BlockPlaceContext ctx) {
        return InteractionResult.FAIL;
    }
    @Override public InteractionResult useOn(UseOnContext ctx) {
        var player = ctx.getPlayer();
        if (player == null) return InteractionResult.FAIL;
        var level = ctx.getLevel();
        var stack = ctx.getItemInHand();
        if (player.isShiftKeyDown()) {
            stack.removeTagKey("Anchor");
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        var plan = Wall.plan(player, stack, ctx.getClickedPos(), ctx.getClickedFace());
        if (!plan.valid()) return InteractionResult.FAIL;
        Wall wall = plan.wall();
        if (plan.first()) {
            var tag = wall.save();
            tag.putString("Dimension", level.dimension().location().toString());
            stack.getOrCreateTag().put("Anchor", tag);
        } else if (!level.isClientSide) {
            UUID id = stack.getTag().hasUUID("RackId") ? stack.getTag().getUUID("RackId") : UUID.randomUUID();
            var state = WallBlock.state(stack, wall.face());
            var placed = new java.util.ArrayList<ArmoryBlockEntity>();
            for (var pos : wall.cells()) {
                if (!level.setBlock(pos, state, 2) || !(level.getBlockEntity(pos) instanceof ArmoryBlockEntity part)) {
                    for (var rollback : placed) level.removeBlock(rollback.getBlockPos(), false);
                    return InteractionResult.FAIL;
                }
                placed.add(part);
            }
            for (var part : placed) part.mount(wall, id);
            stack.removeTagKey("RackId");
            if (!player.isCreative()) stack.shrink(1);
        }
        if (!plan.first()) stack.removeTagKey("Anchor");
        if (!level.isClientSide) level.playSound(null, ctx.getClickedPos(), plan.first() ? SoundEvents.TRIPWIRE_CLICK_ON : SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .7f, 1.3f);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
