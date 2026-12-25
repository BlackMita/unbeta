package net.unbeta.content.client.critter;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import net.unbeta.content.termite.TermiteEntity;

/** A termite: a brown head with dark jaws and feelers, a pale fat body, six legs. */
public class TermiteModel extends SinglePartEntityModel<TermiteEntity> {

    private final ModelPart root, head;
    private final ModelPart[] legs = new ModelPart[6];

    public TermiteModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("head");
        for (int i = 0; i < 6; i++) this.legs[i] = root.getChild("leg" + i);
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        ModelPartData head = root.addChild("head", ModelPartBuilder.create()
                .uv(0, 0).cuboid(-2.0F, -1.5F, -3.0F, 4, 3, 3)
                .uv(14, 0).cuboid(-2.0F, 0.5F, -5.0F, 1, 1, 2)
                .uv(14, 0).mirrored().cuboid(1.0F, 0.5F, -5.0F, 1, 1, 2)
                .uv(24, 0).cuboid(-1.5F, -4.5F, -2.0F, 1, 3, 1)
                .uv(24, 0).mirrored().cuboid(0.5F, -4.5F, -2.0F, 1, 3, 1), ModelTransform.pivot(0.0F, 21.5F, -3.0F));
        root.addChild("body", ModelPartBuilder.create().uv(0, 8).cuboid(-2.5F, -2.0F, 0.0F, 5, 4, 7), ModelTransform.pivot(0.0F, 21.0F, -3.0F));
        for (int i = 0; i < 3; i++) {
            float z = -2.0F + i * 2.0F;
            root.addChild("leg" + i, ModelPartBuilder.create().uv(0, 20).cuboid(-4.0F, 0.0F, -0.5F, 4, 1, 1, new Dilation(0)),
                    ModelTransform.of(-2.5F, 22.0F, z, 0, 0, -0.55F));
            root.addChild("leg" + (i + 3), ModelPartBuilder.create().uv(0, 20).mirrored().cuboid(0.0F, 0.0F, -0.5F, 4, 1, 1, new Dilation(0)),
                    ModelTransform.of(2.5F, 22.0F, z, 0, 0, 0.55F));
        }
        return TexturedModelData.of(data, 32, 32);
    }

    @Override
    public ModelPart getPart() {
        return this.root;
    }

    @Override
    public void setAngles(TermiteEntity termite, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        this.head.yaw = headYaw * MathHelper.RADIANS_PER_DEGREE * 0.5F;
        float walk = limbAngle * 1.8F;
        for (int i = 0; i < 6; i++) {
            float phase = (i % 2 == 0 ? 0 : MathHelper.PI) + (i >= 3 ? MathHelper.PI : 0);
            this.legs[i].yaw = MathHelper.cos(walk + phase) * 0.6F * limbDistance;
        }
    }
}
