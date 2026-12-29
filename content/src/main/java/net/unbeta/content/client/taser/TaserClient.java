package net.unbeta.content.client.taser;

import com.mojang.blaze3d.platform.TextureUtil;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.model.BlazeEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.client.icehold.IcedTexture;
import net.unbeta.content.taser.Taser;
import net.unbeta.content.taser.TaserBlock;
import net.unbeta.content.taser.TazeEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tasers, seen: each line is a wire drawn as a tripwire is, from the taser's prongs to what it holds, with white sparkles
 * running on it. The sparkles are drawn with the wire, on its very curve, so they can't come off it. And the Taze.
 */
public final class TaserClient {

    private TaserClient() {}

    private record Wire(int from, int hand, @Nullable BlockPos at, int target, @Nullable BlockPos block) {}

    private static final Identifier STRING = new Identifier("textures/block/tripwire.png"), SPARK = new Identifier("textures/particle/glow.png");
    private static final Identifier SKIN = new Identifier("unbeta", "taze_skin"), EYES = new Identifier("unbeta", "taze_eyes");
    private static final float HALF_WIDTH = 0.0125F, SPARK_SIZE = 0.075F;
    private static List<Wire> wires = List.of();

    public static void register() {
        BlockRenderLayerMap.INSTANCE.putBlock(TaserBlock.BLOCK, RenderLayer.getCutout());
        EntityRendererRegistry.register(TazeEntity.TYPE, TazeRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(Taser.WIRES, (client, handler, buf, sender) -> {
            List<Wire> now = read(buf);
            client.execute(() -> wires = now);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null) wires = List.of();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(TaserClient::draw);
    }

    private static List<Wire> read(PacketByteBuf buf) {
        List<Wire> out = new ArrayList<>();
        for (int n = buf.readVarInt(); n > 0; n--) {
            int from = -1, hand = 0, target = -1;
            BlockPos at = null, block = null;
            if (buf.readBoolean()) {
                from = buf.readVarInt();
                hand = buf.readByte();
            } else at = buf.readBlockPos();
            if (buf.readBoolean()) target = buf.readVarInt();
            else block = buf.readBlockPos();
            out.add(new Wire(from, hand, at, target, block));
        }
        return out;
    }

    private static void draw(WorldRenderContext context) {
        if (wires.isEmpty() || context.consumers() == null) return;
        ClientWorld world = context.world();
        Vec3d eye = context.camera().getPos();
        float delta = context.tickDelta();
        Vec3d[][] lines = new Vec3d[wires.size()][];
        for (int i = 0; i < lines.length; i++) lines[i] = curve(world, wires.get(i), delta);
        MatrixStack stack = context.matrixStack();
        stack.push();
        stack.translate(-eye.x, -eye.y, -eye.z);
        Matrix4f m = stack.peek().getPositionMatrix();
        Matrix3f normal = stack.peek().getNormalMatrix();
        VertexConsumerProvider consumers = context.consumers();
        VertexConsumer string = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(STRING));
        for (Vec3d[] line : lines) if (line != null) string(world, string, m, normal, line, eye);
        VertexConsumer spark = consumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(SPARK));
        for (int i = 0; i < lines.length; i++) if (lines[i] != null) sparks(spark, m, normal, lines[i], context, world.getTime(), i);
        stack.pop();
    }

    /** The points along a wire, a quarter block apart, hanging the least bit; or null if an end of it can't be seen from here. */
    private static Vec3d @Nullable [] curve(ClientWorld world, Wire w, float delta) {
        Vec3d a, b;
        if (w.at != null) a = TaserBlock.tip(w.at, world.getBlockState(w.at));
        else {
            Entity from = world.getEntityById(w.from);
            if (from == null) return null;
            a = w.hand != Taser.BODY && from instanceof PlayerEntity p ? hand(p, w.hand == Taser.MAIN, delta) : from.getLerpedPos(delta).add(0, from.getHeight() * 0.62, 0);
        }
        if (w.block != null) {
            b = Vec3d.ofCenter(w.block);
            // To the block's face, not its middle.
            b = new Box(w.block).raycast(a, b).orElse(b);
        } else {
            Entity target = world.getEntityById(w.target);
            if (target == null) return null;
            b = target.getLerpedPos(delta).add(0, target.getHeight() * 0.6, 0);
        }
        double length = a.distanceTo(b);
        if (length < 0.01) return null;
        int n = Math.max(2, MathHelper.ceil(length * 4));
        double sag = Math.min(0.3, length * 0.03);
        Vec3d[] out = new Vec3d[n + 1];
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            out[i] = a.lerp(b, t).subtract(0, sag * 4 * t * (1 - t), 0);
        }
        return out;
    }

    /** The prongs of a taser in this one's hand. As with a fishing rod: your own is where the screen shows it. */
    private static Vec3d hand(PlayerEntity p, boolean main, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        int side = (p.getMainArm() == Arm.RIGHT) == main ? 1 : -1;
        if (p == client.player && client.options.getPerspective().isFirstPerson()) {
            Vec3d out = client.gameRenderer.getCamera().getProjection().getPosition(side * 0.93F, 0.17F).multiply(960.0 / client.options.getFov().getValue());
            return client.gameRenderer.getCamera().getPos().add(out);
        }
        float yaw = MathHelper.lerp(delta, p.prevBodyYaw, p.bodyYaw) * MathHelper.RADIANS_PER_DEGREE;
        double s = MathHelper.sin(yaw), c = MathHelper.cos(yaw);
        Vec3d at = p.getLerpedPos(delta);
        return at.add(-c * side * 0.38 - s * 0.72, p.getStandingEyeHeight() - 0.62 - (p.isInSneakingPose() ? 0.19 : 0), -s * side * 0.38 + c * 0.72);
    }

    private static void string(ClientWorld world, VertexConsumer buf, Matrix4f m, Matrix3f normal, Vec3d[] line, Vec3d eye) {
        for (int i = 0; i < line.length - 1; i++) {
            Vec3d a = line[i], b = line[i + 1];
            Vec3d side = b.subtract(a).crossProduct(eye.subtract(a)).normalize().multiply(HALF_WIDTH);
            // Never darker than dusk: there's current in it.
            int light = WorldRenderer.getLightmapCoordinates(world, BlockPos.ofFloored(a));
            light = LightmapTextureManager.pack(Math.max(10, LightmapTextureManager.getBlockLightCoordinates(light)), LightmapTextureManager.getSkyLightCoordinates(light));
            // Two strands of the game's tripwire, one filling the other's gaps.
            for (int k = 0; k < 2; k++) {
                float u = k * 0.4375F, v = k * 0.125F;
                corner(buf, m, normal, a.subtract(side), u, v, light, 1);
                corner(buf, m, normal, a.add(side), u, v + 0.125F, light, 1);
                corner(buf, m, normal, b.add(side), 1 + u, v + 0.125F, light, 1);
                corner(buf, m, normal, b.subtract(side), 1 + u, v, light, 1);
            }
        }
    }

    /** Each sparkle sits somewhere on the wire for three ticks, then somewhere else. */
    private static void sparks(VertexConsumer buf, Matrix4f m, Matrix3f normal, Vec3d[] line, WorldRenderContext context, long time, int which) {
        int count = Math.min(24, 3 + line.length / 4);
        Vec3d right = new Vec3d(context.camera().getHorizontalPlane()).crossProduct(new Vec3d(context.camera().getVerticalPlane())).normalize(), up = new Vec3d(context.camera().getVerticalPlane());
        for (int i = 0; i < count; i++) {
            long turn = (time + i) / 3;
            float age = ((time + i) % 3 + context.tickDelta()) / 3;
            long h = (turn * 0x9E3779B97F4A7C15L ^ (i * 31L + which) * 0xC2B2AE3D27D4EB4FL) * 0xFF51AFD7ED558CCDL;
            h ^= h >>> 32;
            double t = (h & 0xFFFF) / 65535.0 * (line.length - 1);
            int k = Math.min(line.length - 2, (int) t);
            Vec3d at = line[k].lerp(line[k + 1], t - k);
            float size = SPARK_SIZE * (0.6F + (h >>> 16 & 255) / 255F * 0.7F) * (1 - age * 0.5F);
            Vec3d r = right.multiply(size), u = up.multiply(size);
            int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
            corner(buf, m, normal, at.subtract(r).subtract(u), 0, 1, light, 1);
            corner(buf, m, normal, at.add(r).subtract(u), 1, 1, light, 1);
            corner(buf, m, normal, at.add(r).add(u), 1, 0, light, 1);
            corner(buf, m, normal, at.subtract(r).add(u), 0, 0, light, 1);
        }
    }

    private static void corner(VertexConsumer buf, Matrix4f m, Matrix3f normal, Vec3d p, float u, float v, int light, float alpha) {
        buf.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(1, 1, 1, alpha).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(normal, 0, 1, 0).next();
    }

    // ------------------------------------------------------------------ the Taze

    private static final class TazeRenderer extends MobEntityRenderer<TazeEntity, BlazeEntityModel<TazeEntity>> {
        TazeRenderer(EntityRendererFactory.Context context) {
            super(context, new BlazeEntityModel<>(context.getPart(EntityModelLayers.BLAZE)), 0.5F);
            Identifier blaze = new Identifier("textures/entity/blaze.png");
            MinecraftClient.getInstance().getTextureManager().registerTexture(SKIN, new IcedTexture(blaze, IcedTexture.COPPER));
            MinecraftClient.getInstance().getTextureManager().registerTexture(EYES, new GreenEyes());
            this.addFeature(new FeatureRenderer<>(this) {
                @Override
                public void render(MatrixStack matrices, VertexConsumerProvider consumers, int light, TazeEntity taze, float a, float b, float c, float d, float e, float f) {
                    if (!taze.isGreen() || taze.isInvisible()) return;
                    this.getContextModel().render(matrices, consumers.getBuffer(RenderLayer.getEyes(EYES)), LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, 1, 1, 1, 1);
                }
            });
        }

        @Override
        protected int getBlockLight(TazeEntity entity, BlockPos pos) {
            return Math.max(12, super.getBlockLight(entity, pos));
        }

        @Override
        public Identifier getTexture(TazeEntity entity) {
            return SKIN;
        }
    }

    /** Only the eyes of a Blaze's face, in glowing green: two pixels each, and a fainter rim about them. */
    private static final class GreenEyes extends AbstractTexture {
        @Override
        public void load(ResourceManager manager) throws IOException {
            NativeImage image = new NativeImage(64, 32, true);
            for (int x : new int[] {9, 10, 13, 14}) image.setColor(x, 11, 0xFF50FF38);
            for (int x : new int[] {9, 10, 13, 14}) for (int y : new int[] {10, 12}) image.setColor(x, y, 0xFF145A10);
            TextureUtil.prepareImage(this.getGlId(), 0, 64, 32);
            image.upload(0, 0, 0, 0, 0, 64, 32, false, false, false, true);
        }
    }
}
