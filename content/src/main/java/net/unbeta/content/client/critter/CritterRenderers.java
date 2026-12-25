package net.unbeta.content.client.critter;

import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.EyesFeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;
import net.unbeta.content.endersnail.EndersnailEntity;
import net.unbeta.content.endersnail.Endersnails;
import net.unbeta.content.termite.TermiteEntity;
import net.unbeta.content.termite.Termites;

/** Draws termites and Endersnails. */
public final class CritterRenderers {

    private CritterRenderers() {}

    public static final EntityModelLayer TERMITE = new EntityModelLayer(new Identifier("unbeta", "termite"), "main");
    public static final EntityModelLayer SNAIL = new EntityModelLayer(new Identifier("unbeta", "endersnail"), "main");

    public static void register() {
        EntityModelLayerRegistry.registerModelLayer(TERMITE, TermiteModel::data);
        EntityModelLayerRegistry.registerModelLayer(SNAIL, EndersnailModel::data);
        EntityRendererRegistry.register(Termites.TERMITE, TermiteRenderer::new);
        EntityRendererRegistry.register(Endersnails.SNAIL, SnailRenderer::new);
    }

    static class TermiteRenderer extends MobEntityRenderer<TermiteEntity, TermiteModel> {
        private static final Identifier TEX = new Identifier("unbeta", "textures/entity/termite.png");

        TermiteRenderer(EntityRendererFactory.Context ctx) {
            super(ctx, new TermiteModel(ctx.getPart(TERMITE)), 0.2F);
        }

        @Override
        public Identifier getTexture(TermiteEntity e) {
            return TEX;
        }

        @Override
        protected float getLyingAngle(TermiteEntity e) {
            return 180.0F;
        }
    }

    static class SnailRenderer extends MobEntityRenderer<EndersnailEntity, EndersnailModel> {
        private static final Identifier TEX = new Identifier("unbeta", "textures/entity/endersnail.png");
        private static final RenderLayer EYE = RenderLayer.getEyes(new Identifier("unbeta", "textures/entity/endersnail_eye.png"));

        SnailRenderer(EntityRendererFactory.Context ctx) {
            super(ctx, new EndersnailModel(ctx.getPart(SNAIL)), 0.45F);
            this.addFeature(new EyesFeatureRenderer<>(this) {
                @Override
                public RenderLayer getEyesTexture() {
                    return EYE;
                }
            });
        }

        /** A bit bigger than its model. */
        @Override
        protected void scale(EndersnailEntity e, net.minecraft.client.util.math.MatrixStack matrices, float tickDelta) {
            matrices.scale(Endersnails.SCALE, Endersnails.SCALE, Endersnails.SCALE);
        }

        @Override
        public Identifier getTexture(EndersnailEntity e) {
            return TEX;
        }
    }
}
