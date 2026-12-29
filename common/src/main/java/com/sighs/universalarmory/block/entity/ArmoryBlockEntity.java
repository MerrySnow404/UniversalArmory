package com.sighs.universalarmory.block.entity;

import com.sighs.universalarmory.block.ArmoryBlock;
import com.sighs.universalarmory.armory.ArmorySavedData;
import com.sighs.universalarmory.armory.ArmoryStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

public class ArmoryBlockEntity extends BlockEntity {
    private UUID inventoryId = UUID.randomUUID();
    public com.sighs.universalarmory.wall.Wall wall;
    private long rackRevision = -1, rackPage = -1;
    public java.util.List<com.sighs.universalarmory.armory.ArmoryEntry> display = java.util.List.of();

    public void mount(com.sighs.universalarmory.wall.Wall geometry, UUID id) {
        wall = geometry;
        inventoryId = id;
        storage = null;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    public void refreshRack() {
        long page = level.getGameTime() / 960;
        if (rackRevision != storage().revision() || (page != rackPage && storage().size() > 24)) {
            rackRevision = storage().revision();
            rackPage = page;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        if (wall == null) return super.getRenderBoundingBox();
        return new net.minecraft.world.phys.AABB(wall.origin()).minmax(new net.minecraft.world.phys.AABB(
                wall.cell(wall.width() - 1, wall.height() - 1))).inflate(.5);
    }

    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return wall == null ? null : net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        if (wall == null) return tag;
        tag.put("Rack", wall.save());
        if (worldPosition.equals(wall.origin()) && level instanceof ServerLevel) {
            var guns = storage().entries().stream().map(ArmoryStorage.Entry::prototype).filter(stack ->
                    com.sighs.universalarmory.armory.ArmoryItemIdentity.kind(stack) == com.sighs.universalarmory.armory.ArmoryItemIdentity.Kind.GUN).toList();
            var list = new net.minecraft.nbt.ListTag();
            int start = guns.size() <= 24 ? 0 : (int)(level.getGameTime() / 960 * 24 % guns.size());
            for (int i = 0; i < Math.min(24, guns.size()); i++) list.add(guns.get((start + i) % guns.size()).save(new CompoundTag()));
            tag.put("Display", list);
        }
        return tag;
    }
    private ArmoryStorage migrated = new ArmoryStorage(this::setChanged);
    private ArmoryStorage storage;

    public ArmoryBlockEntity(BlockPos pos, BlockState blockState) {
        super(com.sighs.universalarmory.spi.ArmoryServices.platform().armoryBlockEntityType(), pos, blockState);
    }

    public UUID inventoryId() {
        return inventoryId;
    }

    public ArmoryStorage storage() {
        if (!(level instanceof ServerLevel serverLevel)) {
            throw new IllegalStateException("Armory inventory is server-owned");
        }
        if (storage == null) {
            boolean creative = getBlockState().getBlock() instanceof ArmoryBlock block && block.isCreative();
            var inventories = ArmorySavedData.get(serverLevel);
            var existing = inventories.findExisting(inventoryId);
            if (existing != null && existing.isCreative() != creative) inventoryId = UUID.randomUUID();
            storage = inventories.inventory(inventoryId, migrated, creative);
            migrated = new ArmoryStorage(this::setChanged);
            setChanged();
        }
        return storage;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel && !(getBlockState().getBlock() instanceof com.sighs.universalarmory.wall.WallBlock)) {
            storage();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (wall != null) tag.put("Rack", wall.save());
        tag.putUUID("ArmoryId", inventoryId);
        if (level instanceof ServerLevel) {
            storage();
        } else if (storage == null && migrated.size() > 0) {
            tag.put("ArmoryInventory", migrated.save());
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        wall = null;
        if (tag.contains("Rack")) {
            var shape = com.sighs.universalarmory.wall.Wall.read(tag.getCompound("Rack"));
            if (shape.supported() && shape.cells().contains(worldPosition)) wall = shape;
        }
        if (tag.contains("Display")) {
            display = com.sighs.universalarmory.armory.ArmoryEntries.remembered(tag.getList("Display", Tag.TAG_COMPOUND)
                    .stream().map(t -> ItemStack.of((CompoundTag)t)).toList(), com.sighs.universalarmory.armory.ArmoryEntry.Origin.INVENTORY);
        }
        inventoryId = tag.hasUUID("ArmoryId") ? tag.getUUID("ArmoryId") : UUID.randomUUID();
        storage = null;
        migrated = new ArmoryStorage(this::setChanged);
        migrated.load(tag.getList("ArmoryInventory", Tag.TAG_COMPOUND));
        for (Tag value : tag.getList("Items", Tag.TAG_COMPOUND)) {
            ItemStack stack = ItemStack.of((CompoundTag) value);
            if (!stack.isEmpty()) {
                migrated.deposit(stack);
            }
        }
    }
}
