package net.unbeta.content.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.unbeta.content.jackolantern.JackOLanternRegistry;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.InputStream;

/**
 * Wearing a LIT Jack o'Lantern: the same pumpkin overlay an unlit one gives (see JolOverlayMixin),
 * but maroon instead of black - glowing from inside. The maroon picture is made once from the
 * game's own pumpkin overlay (whatever resource pack draws it), keeping its shape and fade.
 */
@Mixin(InGameHud.class)
public abstract class LitJolOverlayMixin {

    @Unique private static final Identifier UNBETA_VANILLA_BLUR = new Identifier("textures/misc/pumpkinblur.png");
    @Unique private static final Identifier UNBETA_MAROON_BLUR = new Identifier("unbeta-content", "dynamic/lit_pumpkinblur");
    /** 0 = not tried yet, 1 = made, -1 = couldn't be made (no overlay then). */
    @Unique private static int unbeta_maroonState = 0;

    @Shadow @Final private MinecraftClient client;

    @Shadow private int scaledWidth;
    @Shadow private int scaledHeight;

    /** Right where vanilla checks the helmet slot for a carved pumpkin. */
    @Inject(method = "render",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                     target = "Lnet/minecraft/entity/player/PlayerInventory;getArmorStack(I)Lnet/minecraft/item/ItemStack;"))
    private void unbeta_litJolOverlay(DrawContext context, float tickDelta, CallbackInfo ci) {
        if (client.player == null || !client.options.getPerspective().isFirstPerson()) return;
        if (!client.player.getInventory().getArmorStack(3).isOf(JackOLanternRegistry.LIT_ITEM)) return;
        if (!unbeta_makeMaroon()) return;
        // Drawn exactly as vanilla draws its pumpkin overlay.
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        context.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        context.drawTexture(UNBETA_MAROON_BLUR, 0, 0, -90, 0.0F, 0.0F, scaledWidth, scaledHeight, scaledWidth, scaledHeight);
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    @Unique
    private boolean unbeta_makeMaroon() {
        if (unbeta_maroonState != 0) return unbeta_maroonState > 0;
        unbeta_maroonState = -1;
        try {
            var res = client.getResourceManager().getResource(UNBETA_VANILLA_BLUR);
            if (res.isEmpty()) return false;
            NativeImage img;
            try (InputStream in = res.get().getInputStream()) {
                img = NativeImage.read(in);
            }
            // Colours are stored ABGR: keep each pixel's alpha, paint it maroon (#800000).
            for (int y = 0; y < img.getHeight(); y++) {
                for (int x = 0; x < img.getWidth(); x++) {
                    int alpha = img.getColor(x, y) >>> 24;
                    img.setColor(x, y, (alpha << 24) | 0x000080);
                }
            }
            client.getTextureManager().registerTexture(UNBETA_MAROON_BLUR, new NativeImageBackedTexture(img));
            unbeta_maroonState = 1;
        } catch (Throwable t) {
            unbeta_maroonState = -1;
        }
        return unbeta_maroonState > 0;
    }
}
