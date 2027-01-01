package net.unbeta.content.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.serialization.Lifecycle;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.server.integrated.IntegratedServerLoader;
import net.minecraft.world.SaveProperties;
import net.unbeta.content.island.Continents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A world with the Continents switch on isn't "experimental": without this, the game would warn when it is made and every time it is opened. */
@Mixin(IntegratedServerLoader.class)
public abstract class ContinentsNoWarningMixin {

    @Unique
    private static boolean unbeta_continents(DataConfiguration data) {
        return data.dataPacks().getEnabled().contains(Continents.PACK) && !FeatureFlags.isNotVanilla(data.enabledFeatures());
    }

    @ModifyVariable(method = "tryLoad", at = @At("HEAD"), argsOnly = true)
    private static Lifecycle unbeta_making(Lifecycle lifecycle, net.minecraft.client.MinecraftClient client, CreateWorldScreen parent) {
        return lifecycle == Lifecycle.experimental() && unbeta_continents(parent.getWorldCreator().getGeneratorOptionsHolder().dataConfiguration())
                ? Lifecycle.stable() : lifecycle;
    }

    @WrapOperation(method = "start(Lnet/minecraft/client/gui/screen/Screen;Ljava/lang/String;ZZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/SaveProperties;getLifecycle()Lcom/mojang/serialization/Lifecycle;"))
    private Lifecycle unbeta_opening(SaveProperties world, Operation<Lifecycle> original) {
        Lifecycle lifecycle = original.call(world);
        return lifecycle == Lifecycle.experimental() && unbeta_continents(world.getDataConfiguration()) ? Lifecycle.stable() : lifecycle;
    }
}
