package net.unbeta.content.client.specs;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.PostEffectPass;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.RaycastContext;
import net.unbeta.content.mixin.PostPassesAccess;
import net.unbeta.content.specs.Enderspecs;

import java.util.ArrayList;
import java.util.List;

/**
 * Through Enderspecs: everything in one colour, the green of an Ender eye; and white glare over it, the more light there
 * is. Out under the noon sun, or looking at a torch from closer than about six blocks, the screen is white; at dusk,
 * or with a torch to one side, part way; in the dark, none at all. Your eyes take a moment to adjust either way. In
 * third person: the same colour, but you see only round yourself, white beyond (EnderspecsFogMixin).
 */
public final class EnderspecsView {

    private EnderspecsView() {}

    /** The Endersnail's and Enderpost's eye. */
    private static final float[] TINT = {125 / 255F, 1F, 143 / 255F};

    private static PostEffectProcessor effect;
    private static boolean broken;
    private static int width, height;
    private static float on, lastOn, glare, lastGlare;
    /** Light-giving blocks round about: x, y, z, how bright (looked for every half second). */
    private static final List<int[]> SOURCES = new ArrayList<>();

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(EnderspecsView::tick);
    }

    private static void tick(MinecraftClient mc) {
        lastOn = on;
        lastGlare = glare;
        boolean worn = mc.player != null && mc.world != null && Enderspecs.worn(mc.player);
        on = MathHelper.clamp(on + (worn ? 0.25F : -0.25F), 0, 1);
        if (!worn || !mc.options.getPerspective().isFirstPerson()) {
            glare = Math.max(0, glare - 0.1F);
            return;
        }
        var world = mc.world;
        var player = mc.player;
        Vec3d eye = player.getEyePos(), look = player.getRotationVec(1F);
        BlockPos at = BlockPos.ofFloored(eye);
        if (mc.world.getTime() % 10 == 0 || SOURCES.isEmpty()) scan(mc, at);

        // Light all round: the blocks' own, and the sky's by day.
        float day = MathHelper.clamp((world.getSkyBrightness(1F) - 0.2F) / 0.8F, 0, 1) * (1 - world.getRainGradient(1F) * 0.4F);
        float block = world.getLightLevel(LightType.BLOCK, at) / 15F, sky = world.getLightLevel(LightType.SKY, at) / 15F;
        float around = Math.max(block * 0.75F, sky * day);
        float target = (float) Math.pow(MathHelper.clamp((around - 0.15F) / 0.75F, 0, 1), 1.5);
        // Looking at a light: blinding up close, less farther off or off to one side.
        float looking = 0;
        for (int[] s : SOURCES) {
            Vec3d to = new Vec3d(s[0] + 0.5, s[1] + 0.5, s[2] + 0.5).subtract(eye);
            double dist = to.length();
            if (dist < 0.5) continue;
            double dot = to.multiply(1 / dist).dotProduct(look);
            if (dot < 0.8) continue;
            float near = MathHelper.clamp((float) (11 - dist) / 5F, 0, 1);
            float aim = (float) MathHelper.clamp((dot - 0.8) / 0.19, 0, 1);
            float g = s[3] / 15F * near * aim * aim;
            if (g <= looking) continue;
            // Only if it's in sight.
            BlockHitResult hit = world.raycast(new RaycastContext(eye, eye.add(to.multiply((dist - 0.6) / dist)),
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player));
            if (hit.getType() == HitResult.Type.MISS) looking = g;
        }
        // Looking toward the sun, with the sky open above.
        float angle = world.getSkyAngle(1F) * MathHelper.TAU;
        Vec3d sun = new Vec3d(-Math.sin(angle), Math.cos(angle), 0);
        float sunLook = sky > 0.9F ? day * (float) MathHelper.clamp((look.dotProduct(sun) - 0.85) / 0.13, 0, 1) : 0;
        target = MathHelper.clamp(target + looking * 1.1F + sunLook, 0, 1);
        // Eyes adjust: dazzled at once, used to the dark again a little slower.
        glare += (target - glare) * (target > glare ? 0.35F : 0.15F);
    }

    /** Wearing them, seen from behind or in front: the white blindness. */
    public static boolean thirdPerson() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.player != null && !mc.options.getPerspective().isFirstPerson() && mc.getCameraEntity() == mc.player && Enderspecs.worn(mc.player);
    }

    private static void scan(MinecraftClient mc, BlockPos at) {
        SOURCES.clear();
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int x = -10; x <= 10; x++) {
            for (int y = -6; y <= 8; y++) {
                for (int z = -10; z <= 10; z++) {
                    var state = mc.world.getBlockState(p.set(at.getX() + x, at.getY() + y, at.getZ() + z));
                    int lum = state.getLuminance();
                    if (lum >= 5) SOURCES.add(new int[] {p.getX(), p.getY(), p.getZ(), lum});
                }
            }
        }
    }

    /** Over the finished world, before the HUD (HeatHazeMixin). */
    public static void draw(float tickDelta) {
        float k = MathHelper.lerp(tickDelta, lastOn, on);
        if (k <= 0.001F || broken) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        var main = mc.getFramebuffer();
        try {
            if (effect == null) {
                effect = new PostEffectProcessor(mc.getTextureManager(), mc.getResourceManager(), main, new Identifier("unbeta", "shaders/post/enderspecs.json"));
                width = height = 0;
            }
            if (width != main.textureWidth || height != main.textureHeight) {
                width = main.textureWidth;
                height = main.textureHeight;
                effect.setupDimensions(width, height);
            }
            for (PostEffectPass pass : ((PostPassesAccess) effect).unbeta$passes()) {
                pass.getProgram().getUniformByNameOrDummy("Strength").set(k);
                pass.getProgram().getUniformByNameOrDummy("Glare").set(MathHelper.lerp(tickDelta, lastGlare, glare));
                pass.getProgram().getUniformByNameOrDummy("Tint").set(TINT[0], TINT[1], TINT[2]);
            }
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            effect.render(tickDelta);
            main.beginWrite(true);
        } catch (Exception e) {
            broken = true;
            net.unbeta.content.UnbetaContent.LOG.error("Couldn't draw the Enderspecs view", e);
        }
    }
}
