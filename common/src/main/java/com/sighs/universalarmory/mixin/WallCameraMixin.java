package com.sighs.universalarmory.mixin;

import com.sighs.universalarmory.client.wall.WallView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class WallCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "setup", at = @At("TAIL"))
    private void armory$frame(BlockGetter level, Entity viewer, boolean thirdPerson, boolean reverse, float tick, CallbackInfo ci) {
        if (!(Minecraft.getInstance().screen instanceof WallView view)) return;
        Camera camera = (Camera)(Object)this;
        float t = view.travel();
        setPosition(camera.getPosition().lerp(view.eye(), t));
        setRotation(Mth.rotLerp(t, camera.getYRot(), view.wall.face().getOpposite().toYRot()), camera.getXRot() * (1 - t));
    }
}
