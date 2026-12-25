package net.unbeta.content.client.critter;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import net.unbeta.content.endersnail.EndersnailEntity;

/** An Endersnail: a long dark foot, a black spiral shell, and one green eye on a stalk that pulls in. */
public class EndersnailModel extends SinglePartEntityModel<EndersnailEntity> {

    private final ModelPart root, head, stalk;

    public EndersnailModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("head");
        this.stalk = this.head.getChild("stalk");
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("foot", ModelPartBuilder.create().uv(0, 0).cuboid(-2.5F, -3.0F, -6.0F, 5, 3, 13), ModelTransform.pivot(0.0F, 24.0F, 0.0F));
        ModelPartData head = root.addChild("head", ModelPartBuilder.create().uv(36, 0).cuboid(-2.0F, -4.0F, -3.0F, 4, 4, 3),
                ModelTransform.pivot(0.0F, 23.0F, -5.0F));
        ModelPartData stalk = head.addChild("stalk", ModelPartBuilder.create().uv(50, 0).cuboid(-0.5F, -7.0F, -0.5F, 1, 7, 1),
                ModelTransform.pivot(0.0F, -4.0F, -1.5F));
        stalk.addChild("eye", ModelPartBuilder.create().uv(54, 0).cuboid(-1.0F, -2.0F, -1.0F, 2, 2, 2), ModelTransform.pivot(0.0F, -7.0F, 0.0F));
        root.addChild("shell", ModelPartBuilder.create().uv(0, 16).cuboid(-3.5F, -9.0F, -4.0F, 7, 9, 8), ModelTransform.pivot(0.0F, 21.0F, 2.0F));
        return TexturedModelData.of(data, 64, 64);
    }

    @Override
    public ModelPart getPart() {
        return this.root;
    }

    @Override
    public void setAngles(EndersnailEntity snail, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        float tick = age - snail.age;
        float tuck = MathHelper.lerp(tick, snail.lastTuck, snail.tuck);
        // Out: the head forward, the stalk up and swaying. In: the head drawn back under the shell, the stalk gone.
        this.head.pivotZ = -5.0F + tuck * 4.5F;
        this.head.pivotY = 23.0F + tuck * 1.0F;
        this.head.yaw = headYaw * MathHelper.RADIANS_PER_DEGREE * 0.4F * (1 - tuck);
        this.stalk.visible = tuck < 0.85F;
        this.stalk.pivotY = -4.0F + tuck * 8.0F;
        this.stalk.pitch = MathHelper.sin(age * 0.07F) * 0.12F + headPitch * MathHelper.RADIANS_PER_DEGREE * 0.3F;
        this.stalk.roll = MathHelper.cos(age * 0.05F) * 0.1F;
    }
}
