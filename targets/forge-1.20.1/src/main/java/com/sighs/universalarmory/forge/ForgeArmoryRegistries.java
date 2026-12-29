package com.sighs.universalarmory.forge;

import com.sighs.universalarmory.Universalarmory;
import com.sighs.universalarmory.block.ArmoryBlock;
import com.sighs.universalarmory.block.ArmoryBlockItem;
import com.sighs.universalarmory.block.entity.ArmoryBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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
    private static final RegistryObject<ArmoryBlock> ARMORY = armory("armory", false, false);
    private static final RegistryObject<ArmoryBlock> CREATIVE_ARMORY = armory("creative_armory", true, false);
    private static final RegistryObject<ArmoryBlock> HOLOGRAPHIC = armory("holographic_armory", false, true);
    private static final RegistryObject<ArmoryBlock> CREATIVE_HOLOGRAPHIC = armory("creative_holographic_armory", true, true);
    private static final RegistryObject<com.sighs.universalarmory.wall.WallBlock> WALL = BLOCKS.register("wall_armory", com.sighs.universalarmory.wall.WallBlock::new);
    static { ITEMS.register("wall_armory", () -> new com.sighs.universalarmory.wall.WallItem(WALL.get())); }
    static final RegistryObject<BlockEntityType<ArmoryBlockEntity>> ARMORY_BLOCK_ENTITY = BLOCK_ENTITIES.register("armory",
            () -> BlockEntityType.Builder.of(ArmoryBlockEntity::new, ARMORY.get(), CREATIVE_ARMORY.get(),
                    HOLOGRAPHIC.get(), CREATIVE_HOLOGRAPHIC.get(), WALL.get()).build(null));
    static final RegistryObject<Item> PORTABLE = ITEMS.register("portable_armament",
            com.sighs.universalarmory.portable.PortableItem::new);
    private static final RegistryObject<CreativeModeTab> TAB = TABS.register("armory", () -> CreativeModeTab.builder()
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> ARMORY.get().asItem().getDefaultInstance())
            .title(Component.translatable("itemGroup.universalarmory"))
            .displayItems((parameters, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get())))
            .build());

    private static RegistryObject<ArmoryBlock> armory(String id, boolean creative, boolean holographic) {
        var block = BLOCKS.register(id, () -> new ArmoryBlock(BlockBehaviour.Properties.copy(Blocks.CRAFTING_TABLE), creative, holographic));
        ITEMS.register(id, () -> new ArmoryBlockItem(block.get()));
        return block;
    }

    private ForgeArmoryRegistries() {
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
    }
}
