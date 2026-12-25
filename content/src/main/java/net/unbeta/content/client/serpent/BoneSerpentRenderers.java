package net.unbeta.content.client.serpent;

import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.EyesFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.unbeta.content.serpent.BoneSerpentEntity;
import net.unbeta.content.serpent.BoneSerpentPartEntity;
import net.unbeta.content.serpent.BoneSerpents;

/** Draws Bone Serpents: the skull with glowing red eyes, and each ribcage and tail segment. */
public final class BoneSerpentRenderers {

    private BoneSerpentRenderers() {}

    static final EntityModelLayer HEAD = new EntityModelLayer(new Identifier("unbeta", "bone_serpent"), "main");
    static final EntityModelLayer BODY = new EntityModelLayer(new Identifier("unbeta", "bone_serpent_part"), "main");
    static final Identifier TEX = new Identifier("unbeta", "textures/entity/bone_serpent.png");
    static final RenderLayer EYES = RenderLayer.getEyes(new Identifier("unbeta", "textures/entity/bone_serpent_eyes.png"));

    public static void register() {
        EntityModelLayerRegistry.registerModelLayer(HEAD, BoneSerpentModels.Head::data);
        EntityModelLayerRegistry.registerModelLayer(BODY, BoneSerpentModels::body);
        EntityRendererRegistry.register(BoneSerpents.SERPENT, HeadRenderer::new);
        EntityRendererRegistry.register(BoneSerpents.PART, PartRenderer::new);
        BlockRenderLayerMap.INSTANCE.putBlock(BoneSerpents.SKULL, RenderLayer.getCutout());
    }

    static class HeadRenderer extends MobEntityRenderer<BoneSerpentEntity, BoneSerpentModels.Head> {
        HeadRenderer(EntityRendererFactory.Context ctx) {
            super(ctx, new BoneSerpentModels.Head(ctx.getPart(HEAD)), 0.5F);
            this.addFeature(new EyesFeatureRenderer<>(this) {
                @Override
                public RenderLayer getEyesTexture() {
                    return EYES;
                }
            });
        }

        @Override
        public Identifier getTexture(BoneSerpentEntity e) {
            return TEX;
        }

        @Override
        protected void scale(BoneSerpentEntity e, MatrixStack matrices, float tickDelta) {
            matrices.scale(1.3F, 1.3F, 1.3F);
        }
    }

    static class PartRenderer extends EntityRenderer<BoneSerpentPartEntity> {
        private final ModelPart rib, tail;

        PartRenderer(EntityRendererFactory.Context ctx) {
            super(ctx);
            ModelPart root = ctx.getPart(BODY);
            this.rib = root.getChild("rib");
            this.tail = root.getChild("tail");
            this.shadowRadius = 0.3F;
        }

        @Override
        public void render(BoneSerpentPartEntity part, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
            float y = MathHelper.lerpAngleDegrees(tickDelta, part.prevYaw, part.getYaw());
            float p = MathHelper.lerp(tickDelta, part.prevPitch, part.getPitch());
            matrices.push();
            matrices.translate(0.0F, 0.42F, 0.0F);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F - y));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-p));
            matrices.scale(-1.25F, -1.25F, 1.25F);
            matrices.translate(0.0F, -1.501F + 0.42F / 1.25F + 0.75F, 0.0F);
            ModelPart model = part.isTail() ? this.tail : this.rib;
            model.render(matrices, buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(TEX)), light, OverlayTexture.DEFAULT_UV);
            matrices.pop();
            super.render(part, yaw, tickDelta, matrices, buffers, light);
        }

        @Override
        public Identifier getTexture(BoneSerpentPartEntity part) {
            return TEX;
        }
    }
}
