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
    public static void draw(MatrixStack matrices, VertexConsumerProvider buffers, int light, ModelPart chassis, ModelPart body,
                            int material, BlockState cargo, float wheels, BlockRenderManager blocks) {
        float base = chassis != null ? PLATE : 0.0F;
        if (body != null && cargo != null && cargo.getRenderType() != BlockRenderType.INVISIBLE) {
            // The cargo stands on the body's floor, three quarters of a block across, as in the old minecarts.
            matrices.push();
            matrices.scale(0.75F, 0.75F, 0.75F);
            matrices.translate(-0.5F, (base + 1.0F - 6.0F) / 16.0F / 0.75F, -0.5F);
            blocks.renderBlockAsEntity(cargo, matrices, buffers, light, OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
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
}
