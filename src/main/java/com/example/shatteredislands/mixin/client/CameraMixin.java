package com.example.shatteredislands.mixin.client;

import com.example.shatteredislands.client.depths.DeathScene;
import com.example.shatteredislands.client.depths.DescentCutscene;
import com.example.shatteredislands.client.depths.FallScene;
import com.example.shatteredislands.client.depths.GrabScene;
import com.example.shatteredislands.client.depths.RiseScene;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts the camera where the cutscenes of a descent want it (client/depths/DescentCutscene, DeathScene, RiseScene, GrabScene), away from the player. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot, float roll);

    @Inject(method = "setup", at = @At("TAIL"))
    private void shatteredislands$cutscene(BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse,
                                           float partialTick, CallbackInfo info) {
        DescentCutscene.View view = FallScene.active() ? FallScene.view(partialTick) : DeathScene.active() ? DeathScene.view(partialTick)
                : RiseScene.active() ? RiseScene.view(partialTick) : GrabScene.active() ? GrabScene.view(partialTick) : DescentCutscene.view(partialTick);
        if (view != null) {
            setRotation(view.yaw(), view.pitch(), 0);
            setPosition(view.at());
            this.detached = view.showPlayer();
        }
    }
}
