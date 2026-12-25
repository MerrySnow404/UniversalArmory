package com.sighs.universalarmory.forge;

import com.sighs.universalarmory.Universalarmory;
import com.sighs.universalarmory.block.ArmoryBlock;
import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

final class ForgeArmoryRegistries {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, Universalarmory.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Universalarmory.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, Universalarmory.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Universalarmory.MODID);
    static final RegistryObject<Block> ARMORY = BLOCKS.register("armory",
            () -> new ArmoryBlock(BlockBehaviour.Properties.copy(Blocks.CRAFTING_TABLE), false));
    private static final RegistryObject<Block> CREATIVE_ARMORY = BLOCKS.register("creative_armory",
            () -> new ArmoryBlock(BlockBehaviour.Properties.copy(Blocks.CRAFTING_TABLE), true));
    private static final RegistryObject<Item> ARMORY_ITEM = ITEMS.register("armory",
            () -> new BlockItem(ARMORY.get(), new Item.Properties()));
    private static final RegistryObject<Item> CREATIVE_ARMORY_ITEM = ITEMS.register("creative_armory",
            () -> new BlockItem(CREATIVE_ARMORY.get(), new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
    static final RegistryObject<BlockEntityType<ArmoryBlockEntity>> ARMORY_BLOCK_ENTITY = BLOCK_ENTITIES.register("armory",
            () -> BlockEntityType.Builder.of(ArmoryBlockEntity::new, ARMORY.get(), CREATIVE_ARMORY.get()).build(null));
    static final RegistryObject<Item> PORTABLE = ITEMS.register("portable_armament",
            com.sighs.universalarmory.portable.PortableItem::new);
    private static final RegistryObject<CreativeModeTab> TAB = TABS.register("armory", () -> CreativeModeTab.builder()
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> ARMORY_ITEM.get().getDefaultInstance())
            .title(Component.translatable("itemGroup.universalarmory"))
            .displayItems((parameters, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get())))
            .build());

    private ForgeArmoryRegistries() {
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
    }
}
