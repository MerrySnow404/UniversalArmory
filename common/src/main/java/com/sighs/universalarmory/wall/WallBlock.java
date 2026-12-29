package com.sighs.universalarmory.wall;

import com.sighs.universalarmory.armory.ArmoryManager;
import com.sighs.universalarmory.armory.ArmoryNetwork;
import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class WallBlock extends BaseEntityBlock {
    public WallBlock() {
        super(Properties.of().strength(1.5f, 6).sound(SoundType.METAL).noOcclusion().noLootTable()
                .pushReaction(PushReaction.BLOCK).lightLevel(state -> 6));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }
    static BlockState state(ItemStack stack, Direction face) {
        return ((BlockItem) stack.getItem()).getBlock().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, face);
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
            case SOUTH -> box(0, 0, 0, 16, 16, 2);
            case NORTH -> box(0, 0, 14, 16, 16, 16);
            case EAST -> box(0, 0, 0, 2, 16, 16);
            default -> box(14, 0, 0, 16, 16, 16);
        };
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ArmoryBlockEntity(pos, state); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (world, pos, s, entity) -> {
            if (entity instanceof ArmoryBlockEntity part && part.wall != null && part.wall.origin().equals(pos)
                    && world.getGameTime() % 10 == 0) part.refreshRack();
        };
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof WallItem && player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof ArmoryBlockEntity part
                && part.wall != null && level.getBlockEntity(part.wall.origin()) instanceof ArmoryBlockEntity root
                && part.wall.equals(root.wall)) {
            ArmoryManager.bind(player, root);
            ArmoryNetwork.open(server, root.getBlockPos());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        Direction side = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockPos back = pos.relative(side.getOpposite());
        if (!level.isClientSide && !level.getBlockState(back).isFaceSturdy(level, back, side)) level.removeBlock(pos, false);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!level.isClientSide && !next.is(this) && level.getBlockEntity(pos) instanceof ArmoryBlockEntity part && part.wall != null) {
            Wall wall = part.wall;
            part.wall = null;
            ItemStack drop = new ItemStack(asItem());
            drop.getOrCreateTag().putUUID("RackId", part.inventoryId());
            for (BlockPos cell : wall.cells()) {
                if (!cell.equals(pos) && level.getBlockEntity(cell) instanceof ArmoryBlockEntity other && wall.equals(other.wall)
                        && part.inventoryId().equals(other.inventoryId())) {
                    other.wall = null;
                    level.removeBlock(cell, false);
                }
            }
            popResource(level, pos, drop);
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
