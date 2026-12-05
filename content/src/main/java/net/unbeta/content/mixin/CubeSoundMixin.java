package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.sound.Channel;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import net.minecraft.client.sound.TickableSoundInstance;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.client.cube.CubeSounds;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Cube planet: sounds on the faces next to the listener's are heard where they are on the cube (see CubeSounds). */
@Mixin(SoundSystem.class)
public abstract class CubeSoundMixin {

    @Shadow @Final private Map<SoundInstance, Channel.SourceManager> sources;

    @WrapOperation(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/SoundInstance;getX()D"))
    private double unbeta_cubePlayX(SoundInstance sound, Operation<Double> original) {
        Vec3d at = CubeSounds.heardAt(sound);
        return at == null ? original.call(sound) : at.x;
    }

    @WrapOperation(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/SoundInstance;getY()D"))
    private double unbeta_cubePlayY(SoundInstance sound, Operation<Double> original) {
        Vec3d at = CubeSounds.heardAt(sound);
        return at == null ? original.call(sound) : at.y;
    }

    @WrapOperation(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/SoundInstance;getZ()D"))
    private double unbeta_cubePlayZ(SoundInstance sound, Operation<Double> original) {
        Vec3d at = CubeSounds.heardAt(sound);
        return at == null ? original.call(sound) : at.z;
    }

    @WrapOperation(method = "tick()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/TickableSoundInstance;getX()D"))
    private double unbeta_cubeTickX(TickableSoundInstance sound, Operation<Double> original) {
        Vec3d at = CubeSounds.heardAt(sound);
        return at == null ? original.call(sound) : at.x;
    }

    @WrapOperation(method = "tick()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/TickableSoundInstance;getY()D"))
    private double unbeta_cubeTickY(TickableSoundInstance sound, Operation<Double> original) {
        Vec3d at = CubeSounds.heardAt(sound);
        return at == null ? original.call(sound) : at.y;
    }

    @WrapOperation(method = "tick()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/TickableSoundInstance;getZ()D"))
    private double unbeta_cubeTickZ(TickableSoundInstance sound, Operation<Double> original) {
        Vec3d at = CubeSounds.heardAt(sound);
        return at == null ? original.call(sound) : at.z;
    }

    /** The listener crossed onto another face: sounds still playing are moved to where they now are, seen from it. */
    @Inject(method = "tick()V", at = @At("TAIL"))
    private void unbeta_cubeTickMove(CallbackInfo ci) {
        int face = CubeSounds.cameraFace();
        if (face == CubeSounds.lastFace) return;
        CubeSounds.lastFace = face;
        if (face < 0) return;
        for (Map.Entry<SoundInstance, Channel.SourceManager> e : this.sources.entrySet()) {
            SoundInstance sound = e.getKey();
            if (sound.isRelative() || sound.getAttenuationType() == SoundInstance.AttenuationType.NONE) continue;
            Vec3d at = CubeSounds.heardAt(sound.getX(), sound.getY(), sound.getZ());
            Vec3d pos = at != null ? at : new Vec3d(sound.getX(), sound.getY(), sound.getZ());
            e.getValue().run(source -> source.setPosition(pos));
        }
    }
}
