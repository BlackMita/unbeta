package net.unbeta.content.client.cart;

import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.unbeta.content.cart.Carts;
import net.unbeta.content.cart.MinecartBodyEntity;

/** Draws a Minecart Body set down on its own: the box, on the ground, with its chest or furnace in it. */
public class MinecartBodyRenderer extends EntityRenderer<MinecartBodyEntity> {

    private final ModelPart body;
    private final BlockRenderManager blocks;

    public MinecartBodyRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.6F;
        this.body = ctx.getPart(CartRendering.BODY_LAYER);
        this.blocks = ctx.getBlockRenderManager();
    }

    @Override
    public void render(MinecartBodyEntity entity, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        super.render(entity, yaw, tickDelta, matrices, buffers, light);
        matrices.push();
        matrices.translate(0.0F, 0.375F, 0.0F);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F - entity.getYaw()));
        float wobble = entity.getWobbleTicks() - tickDelta;
        float strength = Math.max(0.0F, entity.getWobbleStrength() - tickDelta);
        if (wobble > 0.0F) {
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(MathHelper.sin(wobble) * wobble * strength / 10.0F * entity.getWobbleSide()));
        }
        CartRendering.draw(matrices, buffers, light, null, this.body, entity.getMaterial(), entity.displayState(), entity.unbeta$liquid(), 0.0F, this.blocks);
        matrices.pop();
    }

    @Override
    public Identifier getTexture(MinecartBodyEntity entity) {
        return entity.getMaterial() == Carts.WOOD ? CartRendering.WOOD_TEXTURE : CartRendering.IRON_TEXTURE;
    }
}
