package net.unbeta.content.client.cart;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cart.CartBody;
import net.unbeta.content.cart.MinecartChassisEntity;

/**
 * Draws a Minecart Chassis, alone or with its body: set on the rail, turned and tilted with it, wobbling when hit,
 * just as the game draws its own minecarts (so jumps and crossings look the same).
 */
public class UnbetaCartRenderer<T extends AbstractMinecartEntity> extends EntityRenderer<T> {

    private final ModelPart chassis;
    private final ModelPart body;
    private final BlockRenderManager blocks;

    public UnbetaCartRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.7F;
        this.chassis = ctx.getPart(CartRendering.CHASSIS_LAYER);
        this.body = ctx.getPart(CartRendering.BODY_LAYER);
        this.blocks = ctx.getBlockRenderManager();
    }

    @Override
    public void render(T cart, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        super.render(cart, yaw, tickDelta, matrices, buffers, light);
        matrices.push();
        long seed = cart.getId() * 493286711L;
        seed = seed * seed * 4392167121L + seed * 98761L;
        float jx = (((float) (seed >> 16 & 7L) + 0.5F) / 8.0F - 0.5F) * 0.004F;
        float jy = (((float) (seed >> 20 & 7L) + 0.5F) / 8.0F - 0.5F) * 0.004F;
        float jz = (((float) (seed >> 24 & 7L) + 0.5F) / 8.0F - 0.5F) * 0.004F;
        matrices.translate(jx, jy, jz);
        double x = MathHelper.lerp(tickDelta, cart.lastRenderX, cart.getX());
        double y = MathHelper.lerp(tickDelta, cart.lastRenderY, cart.getY());
        double z = MathHelper.lerp(tickDelta, cart.lastRenderZ, cart.getZ());
        Vec3d on = cart.snapPositionToRail(x, y, z);
        float pitch = MathHelper.lerp(tickDelta, cart.prevPitch, cart.getPitch());
        if (on != null) {
            Vec3d ahead = cart.snapPositionToRailWithOffset(x, y, z, 0.3F);
            Vec3d behind = cart.snapPositionToRailWithOffset(x, y, z, -0.3F);
            if (ahead == null) ahead = on;
            if (behind == null) behind = on;
            matrices.translate(on.x - x, (ahead.y + behind.y) / 2.0 - y, on.z - z);
            Vec3d along = behind.add(-ahead.x, -ahead.y, -ahead.z);
            if (along.length() != 0.0) {
                along = along.normalize();
                yaw = (float) (Math.atan2(along.z, along.x) * 180.0 / Math.PI);
                pitch = (float) (Math.atan(along.y) * 73.0);
            }
        }
        matrices.translate(0.0F, 0.375F, 0.0F);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F - yaw));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-pitch));
        float wobble = cart.getDamageWobbleTicks() - tickDelta;
        float strength = Math.max(0.0F, cart.getDamageWobbleStrength() - tickDelta);
        if (wobble > 0.0F) {
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(MathHelper.sin(wobble) * wobble * strength / 10.0F * cart.getDamageWobbleSide()));
        }
        // The cart's length runs this way in the world; the wheels roll along it.
        double rad = Math.toRadians(yaw);
        float wheels = CartRendering.wheelAngle(cart, x, z, Math.cos(rad), Math.sin(rad));
        boolean hasBody = !(cart instanceof MinecartChassisEntity);
        int material = cart instanceof CartBody b ? b.unbeta$material() : 0;
        BlockState cargo = hasBody ? cart.getContainedBlock() : Blocks.AIR.getDefaultState();
        int liquid = cart instanceof net.unbeta.content.cart.LoadHolder load ? load.unbeta$liquid() : 0;
        CartRendering.draw(matrices, buffers, light, this.chassis, hasBody ? this.body : null, material, cargo, liquid, wheels, this.blocks);
        if (cart instanceof net.unbeta.content.cart.UnbetaFurnaceCartEntity) {
            // An engine's smoke stack, on top of its blast furnace (only to look at: nothing bumps into it).
            matrices.push();
            matrices.translate(-0.11F, (CartRendering.PLATE - 5.0F) / 16.0F + 0.75F, -0.11F);
            matrices.scale(0.22F, 0.42F, 0.22F);
            this.blocks.renderBlockAsEntity(net.minecraft.block.Blocks.POLISHED_BASALT.getDefaultState(), matrices, buffers, light, net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
        matrices.pop();
    }

    @Override
    public Identifier getTexture(T cart) {
        return CartRendering.CHASSIS_TEXTURE;
    }
}
