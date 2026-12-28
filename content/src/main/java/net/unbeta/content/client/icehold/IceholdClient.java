package net.unbeta.content.client.icehold;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.entity.EmptyEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.ProjectileEntityRenderer;
import net.minecraft.client.render.entity.model.BlazeEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.unbeta.content.icehold.FreezeEntity;
import net.unbeta.content.icehold.FreezicleEntity;
import net.unbeta.content.icehold.GustEntity;
import net.unbeta.content.icehold.Icehold;
import net.unbeta.content.icehold.IceholdPlan;
import net.unbeta.content.icehold.IceholdWeather;
import org.joml.Matrix4f;

/** An Icehold, seen: the snow that never stops falling on it, the Freeze, its gusts and Freezicles. */
public final class IceholdClient {

    private IceholdClient() {}

    private static final Identifier SNOW = new Identifier("textures/environment/snow.png");
    private static final Identifier FREEZE = new Identifier("unbeta", "freeze_skin"), FREEZICLE = new Identifier("unbeta", "freezicle_skin");
    private static boolean near;
    private static int cx, cz;
    private static float now, before;

    public static void register() {
        EntityRendererRegistry.register(FreezeEntity.TYPE, FreezeRenderer::new);
        EntityRendererRegistry.register(GustEntity.TYPE, EmptyEntityRenderer::new);
        EntityRendererRegistry.register(FreezicleEntity.TYPE, FreezicleRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(IceholdWeather.PACKET, (client, handler, buf, sender) -> {
            boolean is = buf.readBoolean();
            int x = is ? buf.readInt() : 0, z = is ? buf.readInt() : 0;
            client.execute(() -> {
                near = is;
                if (is) {
                    cx = x;
                    cz = z;
                }
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            before = now;
            if (client.world == null) {
                near = false;
                now = before = 0;
                return;
            }
            float want = 0;
            if (near) {
                Vec3d at = client.gameRenderer.getCamera().getPos();
                double out = Math.hypot(at.x - cx, at.z - cz) - IceholdPlan.HALF;
                want = (float) (MathHelper.clamp(1 - out / 20, 0, 1) * MathHelper.clamp((at.y - Icehold.BASE + 14) / 12, 0, 1));
            }
            now += MathHelper.clamp(want - now, -0.03F, 0.03F);
        });
        WorldRenderEvents.LAST.register(IceholdClient::snow);
    }

    /** Falling snow all about the viewer, wherever the sky is open above, whatever the weather. */
    private static void snow(WorldRenderContext context) {
        float strength = MathHelper.lerp(context.tickDelta(), before, now);
        if (strength <= 0.01F) return;
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = context.world();
        Vec3d eye = context.camera().getPos();
        int ex = MathHelper.floor(eye.x), ey = MathHelper.floor(eye.y), ez = MathHelper.floor(eye.z);
        int r = MinecraftClient.isFancyGraphicsOrBetter() ? 10 : 5;
        float time = (float) (world.getTime() % 72000L) + context.tickDelta();
        Matrix4f m = context.matrixStack().peek().getPositionMatrix();
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        client.gameRenderer.getLightmapTextureManager().enable();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getParticleProgram);
        RenderSystem.setShaderTexture(0, SNOW);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR_LIGHT);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int z = ez - r; z <= ez + r; z++) {
            for (int x = ex - r; x <= ex + r; x++) {
                if (Math.hypot(x + 0.5 - cx, z + 0.5 - cz) > IceholdPlan.HALF + 16) continue;
                double dx = x + 0.5 - eye.x, dz = z + 0.5 - eye.z, d = Math.sqrt(dx * dx + dz * dz);
                if (d > r || d < 0.01) continue;
                int ground = world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
                int y0 = Math.max(ey - r, Math.max(ground, Icehold.BASE - 14)), y1 = Math.max(ey + r, y0);
                if (y1 <= y0) continue;
                // Each column its own pace, sway and place in the picture.
                long h = (x * 3129871L ^ z * 116129781L) * 0x5DEECE66DL + 11;
                float a = (h >>> 16 & 1023) / 1023F, b = (h >>> 28 & 1023) / 1023F, c = (h >>> 40 & 1023) / 1023F;
                float down = -((world.getTime() & 511L) + context.tickDelta()) / 512F * 2;
                float u = a + time * 0.004F * (b - 0.5F), v = c + MathHelper.sin(time * 0.02F + a * 6.28F) * 0.08F;
                float alpha = (float) ((1 - d * d / (r * r)) * 0.4 + 0.45) * strength;
                int light = WorldRenderer.getLightmapCoordinates(world, pos.set(x, Math.max(ground, ey), z));
                int block = LightmapTextureManager.getBlockLightCoordinates(light), sky = LightmapTextureManager.getSkyLightCoordinates(light);
                int lit = LightmapTextureManager.pack((block * 3 + 15) / 4, (sky * 3 + 15) / 4);
                float ox = (float) (-dz / d * 0.5), oz = (float) (dx / d * 0.5);
                float px = (float) dx, pz = (float) dz, top = (float) (y1 - eye.y), low = (float) (y0 - eye.y);
                buf.vertex(m, px - ox, top, pz - oz).texture(u, y0 * 0.25F + down + v).color(1, 1, 1, alpha).light(lit).next();
                buf.vertex(m, px + ox, top, pz + oz).texture(1 + u, y0 * 0.25F + down + v).color(1, 1, 1, alpha).light(lit).next();
                buf.vertex(m, px + ox, low, pz + oz).texture(1 + u, y1 * 0.25F + down + v).color(1, 1, 1, alpha).light(lit).next();
                buf.vertex(m, px - ox, low, pz - oz).texture(u, y1 * 0.25F + down + v).color(1, 1, 1, alpha).light(lit).next();
            }
        }
        Tessellator.getInstance().draw();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        client.gameRenderer.getLightmapTextureManager().disable();
    }

    private static final class FreezeRenderer extends MobEntityRenderer<FreezeEntity, BlazeEntityModel<FreezeEntity>> {
        FreezeRenderer(EntityRendererFactory.Context context) {
            super(context, new BlazeEntityModel<>(context.getPart(EntityModelLayers.BLAZE)), 0.5F);
            MinecraftClient.getInstance().getTextureManager().registerTexture(FREEZE, new IcedTexture(new Identifier("textures/entity/blaze.png")));
        }

        @Override
        protected int getBlockLight(FreezeEntity entity, BlockPos pos) {
            return 15;
        }

        @Override
        public Identifier getTexture(FreezeEntity entity) {
            return FREEZE;
        }
    }

    private static final class FreezicleRenderer extends ProjectileEntityRenderer<FreezicleEntity> {
        FreezicleRenderer(EntityRendererFactory.Context context) {
            super(context);
            MinecraftClient.getInstance().getTextureManager().registerTexture(FREEZICLE, new IcedTexture(new Identifier("textures/entity/projectiles/arrow.png")));
        }

        @Override
        public Identifier getTexture(FreezicleEntity entity) {
            return FREEZICLE;
        }
    }
}
