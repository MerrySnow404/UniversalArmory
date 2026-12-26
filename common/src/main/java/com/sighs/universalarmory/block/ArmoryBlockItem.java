package com.sighs.universalarmory.block;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

public final class ArmoryBlockItem extends BlockItem {
    public ArmoryBlockItem(ArmoryBlock block) {
        super(block, new Properties().rarity(block.isCreative() ? Rarity.EPIC : Rarity.COMMON));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return ((ArmoryBlock) getBlock()).isCreative() || super.isFoil(stack);
    }
}
