package net.unbeta.content.client.bee;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.EntityModelPartNames;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.unbeta.content.bee.BeeSwarmEntity;

/** A swarm drawn as its bees: 3 to 5 tiny ones (one per point of health), darting about inside their block. */
public class BeeSwarmRenderer extends EntityRenderer<BeeSwarmEntity> {

    private static final Identifier CALM = new Identifier("textures/entity/bee/bee.png");
    private static final Identifier ANGRY = new Identifier("textures/entity/bee/bee_angry.png");
    private static final Identifier NECTAR = new Identifier("textures/entity/bee/bee_nectar.png");
    private static final float SIZE = 0.22F;

    private final ModelPart root;
    private final ModelPart rightWing, leftWing, frontLegs, middleLegs, backLegs;

    public BeeSwarmRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        this.root = ctx.getPart(EntityModelLayers.BEE);
        ModelPart bone = this.root.getChild(EntityModelPartNames.BONE);
        this.rightWing = bone.getChild(EntityModelPartNames.RIGHT_WING);
        this.leftWing = bone.getChild(EntityModelPartNames.LEFT_WING);
        this.frontLegs = bone.getChild("front_legs");
        this.middleLegs = bone.getChild("middle_legs");
        this.backLegs = bone.getChild("back_legs");
        this.shadowRadius = 0.15F;
    }

    @Override
    public void render(BeeSwarmEntity swarm, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        Identifier tex = swarm.isAngry() ? ANGRY : swarm.hasNectar() ? NECTAR : CALM;
        VertexConsumer vc = buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(tex));
        float t = swarm.age + tickDelta;
        int n = swarm.bees();
        float speed = swarm.isAngry() ? 1.8F : 1.0F;
        float wing = MathHelper.cos(t * 120.32113F * MathHelper.RADIANS_PER_DEGREE) * MathHelper.PI * 0.15F;
        this.rightWing.yaw = 0;
        this.rightWing.roll = wing;
        this.leftWing.yaw = 0;
        this.leftWing.roll = -wing;
        this.frontLegs.pitch = this.middleLegs.pitch = this.backLegs.pitch = MathHelper.PI / 4;
        int seed = swarm.getId() * 31;
        for (int i = 0; i < n; i++) {
            float a = seed + i * 2.399F;   // spread out
            float p = t * 0.09F * speed * (1.0F + i * 0.13F) + a;
            float x = 0.30F * MathHelper.sin(p) + 0.08F * MathHelper.sin(t * 0.37F + a * 3);
            float y = 0.45F + 0.22F * MathHelper.sin(t * 0.11F * speed + a * 1.7F) + 0.05F * MathHelper.sin(t * 0.9F + a);
            float z = 0.30F * MathHelper.cos(p * 1.21F + a) + 0.08F * MathHelper.cos(t * 0.29F + a * 2);
            // Face the way it's going.
            float dx = 0.30F * MathHelper.cos(p);
            float dz = -0.30F * 1.21F * MathHelper.sin(p * 1.21F + a);
            float face = (float) (MathHelper.atan2(dx, dz) * MathHelper.DEGREES_PER_RADIAN);
            matrices.push();
            matrices.translate(x, y, z);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(face));
            matrices.scale(-SIZE, -SIZE, SIZE);
            matrices.translate(0.0F, -1.501F, 0.0F);
            this.root.render(matrices, vc, light, OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
        super.render(swarm, yaw, tickDelta, matrices, buffers, light);
    }

    @Override
    public Identifier getTexture(BeeSwarmEntity swarm) {
        return CALM;
    }
}
