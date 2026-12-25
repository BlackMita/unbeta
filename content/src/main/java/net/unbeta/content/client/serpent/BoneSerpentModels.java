package net.unbeta.content.client.serpent;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import net.unbeta.content.serpent.BoneSerpentEntity;

/** The Bone Serpent's skull (the head entity), and the ribcage and tail of its body segments. */
public final class BoneSerpentModels {

    private BoneSerpentModels() {}

    /** The skull: a long bony head with a snapping jaw and three dark spines raked back. */
    public static class Head extends SinglePartEntityModel<BoneSerpentEntity> {
        private final ModelPart root, jaw;

        public Head(ModelPart root) {
            this.root = root.getChild("skull");
            this.jaw = this.root.getChild("jaw");
        }

        public static TexturedModelData data() {
            ModelData data = new ModelData();
            ModelPartData skull = data.getRoot().addChild("skull", ModelPartBuilder.create()
                    .uv(0, 0).cuboid(-4.0F, -4.0F, -5.0F, 8, 7, 9)
                    .uv(0, 16).cuboid(-3.0F, -2.0F, -10.0F, 6, 3, 5), ModelTransform.pivot(0.0F, 18.0F, 0.0F));
            skull.addChild("jaw", ModelPartBuilder.create().uv(22, 16).cuboid(-3.0F, 0.0F, -7.0F, 6, 2, 7),
                    ModelTransform.pivot(0.0F, 1.0F, -3.0F));
            for (int i = 0; i < 3; i++) {
                skull.addChild("spine" + i, ModelPartBuilder.create().uv(34, 0).cuboid(-0.5F, -6.0F, 0.0F, 1, 6, 4),
                        ModelTransform.of(-2.0F + i * 2.0F, -4.0F, -1.0F + i * 0.5F, -0.6F, 0, (i - 1) * 0.25F));
            }
            return TexturedModelData.of(data, 64, 32);
        }

        @Override
        public ModelPart getPart() {
            return this.root;
        }

        @Override
        public void setAngles(BoneSerpentEntity e, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
            this.root.pitch = headPitch * MathHelper.RADIANS_PER_DEGREE;
            this.jaw.pitch = 0.15F + Math.max(0, MathHelper.sin(age * 0.25F)) * 0.35F;
        }
    }

    /** A body segment: a spine with two pairs of ribs arching down around nothing; or, for the tail, a tapering spine. */
    public static TexturedModelData body() {
        ModelData data = new ModelData();
        ModelPartData rib = data.getRoot().addChild("rib", ModelPartBuilder.create()
                .uv(0, 0).cuboid(-1.0F, -7.0F, -6.0F, 2, 2, 12), ModelTransform.pivot(0.0F, 18.0F, 0.0F));
        for (int k = 0; k < 2; k++) {
            float z = k == 0 ? -3.5F : 1.5F;
            rib.addChild("top" + k, ModelPartBuilder.create().uv(0, 14).cuboid(-5.0F, -6.0F, z, 10, 1, 1), ModelTransform.NONE);
            rib.addChild("left" + k, ModelPartBuilder.create().uv(24, 14).cuboid(4.0F, -6.0F, z, 1, 8, 1), ModelTransform.NONE);
            rib.addChild("right" + k, ModelPartBuilder.create().uv(24, 14).cuboid(-5.0F, -6.0F, z, 1, 8, 1), ModelTransform.NONE);
            rib.addChild("foot" + k, ModelPartBuilder.create().uv(28, 14).cuboid(-4.0F, 1.0F, z, 2, 1, 1)
                    .uv(28, 14).cuboid(2.0F, 1.0F, z, 2, 1, 1), ModelTransform.NONE);
        }
        data.getRoot().addChild("tail", ModelPartBuilder.create()
                .uv(44, 0).cuboid(-1.0F, -7.0F, -6.0F, 2, 2, 8)
                .uv(44, 0).cuboid(-0.5F, -6.5F, 2.0F, 1, 1, 7)
                .uv(48, 10).cuboid(-0.5F, -9.0F, 0.0F, 1, 2, 6), ModelTransform.pivot(0.0F, 18.0F, 0.0F));
        return TexturedModelData.of(data, 64, 32);
    }
}
