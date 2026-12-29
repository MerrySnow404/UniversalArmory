package com.sighs.universalarmory;

import com.sighs.universalarmory.block.ArmoryBlock;
import com.sighs.universalarmory.gui.ArmoryScreen;
import com.sighs.universalarmory.gui.HolographicArmory;
import net.minecraft.client.Minecraft;

public final class GUI {
    private GUI() {
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new ArmoryScreen());
    }

    public static void close() {
        HolographicArmory.closeProjection();
        Minecraft.getInstance().setScreen(null);
    }

    public static void openBound(net.minecraft.core.BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null
                || !(minecraft.level.getBlockEntity(pos) instanceof com.sighs.universalarmory.block.entity.ArmoryBlockEntity armory)) {
            return;
        }
        HolographicArmory.replaceActive();
        com.sighs.universalarmory.armory.ArmoryManager.bind(minecraft.player, armory);
        com.sighs.universalarmory.armory.ArmoryClientState.begin(pos);
        if (armory.wall != null) {
            minecraft.setScreen(new com.sighs.universalarmory.client.wall.WallView(armory));
        } else if (armory.getBlockState().getBlock() instanceof ArmoryBlock block && block.isHolographic()) {
            HolographicArmory.project(armory);
        } else if (minecraft.screen instanceof ArmoryScreen screen) {
            screen.resetBoundView();
        } else {
            open();
        }
    }
}
