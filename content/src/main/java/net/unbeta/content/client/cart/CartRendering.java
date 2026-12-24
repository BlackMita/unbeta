package net.unbeta.content.client.cart;

import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.unbeta.content.cart.Carts;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * How Unbeta's minecarts look. The chassis: a dark steel frame on four small wheels (which turn as it rolls), under
 * a flat plate. The body: an open box of iron or wood, standing on the plate (or on the ground by itself), with its
 * chest or furnace inside. Drawn in the game's model space: y down, from 6 px above the rail.
 */
public final class CartRendering {

    private CartRendering() {}

    public static final EntityModelLayer CHASSIS_LAYER = new EntityModelLayer(new Identifier("unbeta-content", "minecart_chassis"), "main");
    public static final EntityModelLayer BODY_LAYER = new EntityModelLayer(new Identifier("unbeta-content", "minecart_body"), "main");
    public static final Identifier CHASSIS_TEXTURE = new Identifier("unbeta-content", "textures/entity/minecart_chassis.png");
    public static final Identifier IRON_TEXTURE = new Identifier("unbeta-content", "textures/entity/minecart_body_iron.png");
    public static final Identifier WOOD_TEXTURE = new Identifier("unbeta-content", "textures/entity/minecart_body_wood.png");

    /** How high the chassis's plate is, in pixels: a body on a chassis stands this much higher. */
    public static final float PLATE = 5.5F;
    /** A wheel's radius, in blocks (it turns once for every 2 pi of these). */
    private static final double WHEEL_RADIUS = 1.5 / 16.0;
    private static final float[][] WHEELS = {{5.5F, 6.5F}, {-5.5F, 6.5F}, {5.5F, -6.5F}, {-5.5F, -6.5F}};

    public static TexturedModelData chassisModel() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("platform", ModelPartBuilder.create().uv(0, 0).cuboid(-9.5F, 0.5F, -7.5F, 19, 1, 15), ModelTransform.NONE);
        root.addChild("frame", ModelPartBuilder.create().uv(0, 16).cuboid(-7.0F, 1.5F, -4.5F, 14, 3, 9), ModelTransform.NONE);
        for (int i = 0; i < WHEELS.length; i++) {
            float x = WHEELS[i][0], z = WHEELS[i][1];
            float bearingZ = z > 0 ? 4.5F : -5.5F;
            root.addChild("bearing" + i, ModelPartBuilder.create().uv(70, 6).cuboid(x - 1.0F, 2.0F, bearingZ, 2, 3, 1), ModelTransform.NONE);
            root.addChild("wheel" + i, ModelPartBuilder.create().uv(70, 0).cuboid(-1.5F, -1.5F, -1.0F, 3, 3, 2), ModelTransform.pivot(x, 4.5F, z));
        }
        return TexturedModelData.of(data, 128, 32);
    }

    public static TexturedModelData bodyModel() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("end_a", ModelPartBuilder.create().uv(0, 0).cuboid(-9.5F, -2.0F, -7.5F, 2, 8, 15), ModelTransform.NONE);
        root.addChild("end_b", ModelPartBuilder.create().uv(0, 0).cuboid(7.5F, -2.0F, -7.5F, 2, 8, 15), ModelTransform.NONE);
        root.addChild("side_a", ModelPartBuilder.create().uv(0, 23).cuboid(-7.5F, -2.0F, -7.5F, 15, 8, 2), ModelTransform.NONE);
        root.addChild("side_b", ModelPartBuilder.create().uv(0, 23).cuboid(-7.5F, -2.0F, 5.5F, 15, 8, 2), ModelTransform.NONE);
        root.addChild("floor", ModelPartBuilder.create().uv(0, 33).cuboid(-9.0F, 5.0F, -7.0F, 18, 1, 14), ModelTransform.NONE);
        return TexturedModelData.of(data, 64, 64);
    }

    // ---- Wheels ----

    /** Per cart: where it was last drawn, and how far round its wheels are. */
    private static final Map<Entity, double[]> WHEEL_STATE = new WeakHashMap<>();

    /**
     * How far round a cart's wheels are, in radians: they turn by how far it has rolled along its length since it
     * was last drawn (forward one way, backward the other), so they keep pace with it at any speed.
     */
    public static float wheelAngle(Entity cart, double x, double z, double alongX, double alongZ) {
        double[] s = WHEEL_STATE.computeIfAbsent(cart, c -> new double[] {x, z, 0.0});
        double dx = x - s[0], dz = z - s[1];
        s[0] = x;
        s[1] = z;
        // A jump (a teleport, an edge of the cube) is not rolling.
        if (dx * dx + dz * dz < 4.0) s[2] = (s[2] + (dx * alongX + dz * alongZ) / WHEEL_RADIUS) % (Math.PI * 2.0);
        return (float) s[2];
    }

    // ---- Drawing ----

    /**
     * Draws a cart in the frame the renderer has set up (turned and tilted with the cart, 6 px above the rail): the
     * chassis if {@code chassis} is given, the body of {@code material} if {@code body} is given, and the cargo.
     */
    private static ModelPart bellBody;

    public static void draw(MatrixStack matrices, VertexConsumerProvider buffers, int light, ModelPart chassis, ModelPart body,
                            int material, BlockState cargo, float wheels, BlockRenderManager blocks) {
        draw(matrices, buffers, light, chassis, body, material, cargo, 0, wheels, blocks);
    }

    public static void draw(MatrixStack matrices, VertexConsumerProvider buffers, int light, ModelPart chassis, ModelPart body,
                            int material, BlockState cargo, int liquid, float wheels, BlockRenderManager blocks) {
        float base = chassis != null ? PLATE : 0.0F;
        if (body != null && cargo != null && !cargo.isAir()) {
            // The cargo stands on the body's floor, three quarters of a block across, as in the old minecarts.
            matrices.push();
            matrices.scale(0.75F, 0.75F, 0.75F);
            matrices.translate(-0.5F, (base + 1.0F - 6.0F) / 16.0F / 0.75F, -0.5F);
            if (cargo.getRenderType() != BlockRenderType.INVISIBLE) {
                blocks.renderBlockAsEntity(cargo, matrices, buffers, light, OverlayTexture.DEFAULT_UV);
                if (cargo.isOf(net.minecraft.block.Blocks.BELL)) {
                    // The bell itself hangs in its frame (in the world its block entity draws it).
                    if (bellBody == null) bellBody = net.minecraft.client.MinecraftClient.getInstance().getEntityModelLoader()
                            .getModelPart(net.minecraft.client.render.entity.model.EntityModelLayers.BELL).getChild("bell_body");
                    bellBody.render(matrices, net.minecraft.client.render.block.entity.BellBlockEntityRenderer.BELL_BODY_TEXTURE
                            .getVertexConsumer(buffers, net.minecraft.client.render.RenderLayer::getEntitySolid), light, OverlayTexture.DEFAULT_UV);
                }
            } else {
                // Drawn by its block entity in the world (a sign, a head): shown here as its item.
                matrices.translate(0.5F, 0.5F, 0.5F);
                net.minecraft.client.MinecraftClient.getInstance().getItemRenderer().renderItem(
                        new net.minecraft.item.ItemStack(cargo.getBlock()), net.minecraft.client.render.model.json.ModelTransformationMode.FIXED,
                        light, OverlayTexture.DEFAULT_UV, matrices, buffers, null, 0);
            }
            matrices.pop();
        }
        if (body != null && liquid != 0) drawLiquid(matrices, buffers, light, base, liquid);
        matrices.push();
        matrices.scale(-1.0F, -1.0F, 1.0F);
        if (chassis != null) {
            for (int i = 0; i < WHEELS.length; i++) chassis.getChild("wheel" + i).roll = wheels;
            chassis.render(matrices, buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(CHASSIS_TEXTURE)), light, OverlayTexture.DEFAULT_UV);
        }
        if (body != null) {
            matrices.translate(0.0F, -base / 16.0F, 0.0F);
            Identifier texture = material == Carts.WOOD ? WOOD_TEXTURE : IRON_TEXTURE;
            body.render(matrices, buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(texture)), light, OverlayTexture.DEFAULT_UV);
        }
        matrices.pop();
    }

    /** A bucketful of water, lava or milk filling the body to just under its rim. */
    private static void drawLiquid(MatrixStack matrices, VertexConsumerProvider buffers, int light, float base, int liquid) {
        net.minecraft.block.BlockState fluid = liquid == net.unbeta.content.cart.CartLoad.LAVA
                ? net.minecraft.block.Blocks.LAVA.getDefaultState() : net.minecraft.block.Blocks.WATER.getDefaultState();
        net.minecraft.client.texture.Sprite sprite = net.minecraft.client.MinecraftClient.getInstance().getBakedModelManager()
                .getBlockModels().getModelParticleSprite(fluid);
        int color = switch (liquid) {
            case net.unbeta.content.cart.CartLoad.WATER -> 0x3F76E4;
            case net.unbeta.content.cart.CartLoad.MILK -> 0xF4F1E8;
            default -> 0xFFFFFF;
        };
        int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
        int lit = liquid == net.unbeta.content.cart.CartLoad.LAVA ? net.minecraft.client.render.LightmapTextureManager.MAX_LIGHT_COORDINATE : light;
        int alpha = liquid == net.unbeta.content.cart.CartLoad.WATER ? 210 : 255;
        float y = (base + 1.0F) / 16.0F, x = 7.5F / 16.0F, z = 5.5F / 16.0F;
        float u0 = sprite.getFrameU(0), u1 = sprite.getFrameU(15), v0 = sprite.getFrameV(0), v1 = sprite.getFrameV(11);
        net.minecraft.client.render.VertexConsumer vc = buffers.getBuffer(RenderLayer.getEntityTranslucent(net.minecraft.client.texture.SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE));
        MatrixStack.Entry e = matrices.peek();
        org.joml.Matrix4f m = e.getPositionMatrix();
        org.joml.Matrix3f n = e.getNormalMatrix();
        vc.vertex(m, -x, y, -z).color(r, g, b, alpha).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(lit).normal(n, 0, 1, 0).next();
        vc.vertex(m, -x, y, z).color(r, g, b, alpha).texture(u0, v1).overlay(OverlayTexture.DEFAULT_UV).light(lit).normal(n, 0, 1, 0).next();
        vc.vertex(m, x, y, z).color(r, g, b, alpha).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(lit).normal(n, 0, 1, 0).next();
        vc.vertex(m, x, y, -z).color(r, g, b, alpha).texture(u1, v0).overlay(OverlayTexture.DEFAULT_UV).light(lit).normal(n, 0, 1, 0).next();
    }
}
