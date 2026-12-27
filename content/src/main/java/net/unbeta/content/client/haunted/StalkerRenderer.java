package net.unbeta.content.client.haunted;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.unbeta.content.haunted.StalkerEntity;

import java.io.IOException;
import java.io.InputStream;

/** A player's body, less whatever this Stalker lacks, in the game's own default skin darkened, its eyes blank. */
public class StalkerRenderer extends MobEntityRenderer<StalkerEntity, PlayerEntityModel<StalkerEntity>> {

    private static final Identifier SKIN = new Identifier("unbeta", "stalker_skin");

    public StalkerRenderer(EntityRendererFactory.Context context) {
        super(context, new PlayerEntityModel<>(context.getPart(EntityModelLayers.PLAYER), false), 0.5F);
        MinecraftClient.getInstance().getTextureManager().registerTexture(SKIN, new Skin());
    }

    @Override
    public Identifier getTexture(StalkerEntity entity) {
        return SKIN;
    }

    @Override
    protected void scale(StalkerEntity entity, MatrixStack matrices, float amount) {
        matrices.scale(0.9375F, 0.9375F, 0.9375F);
    }

    @Override
    public void render(StalkerEntity e, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        PlayerEntityModel<StalkerEntity> m = this.model;
        int lacks = e.missing();
        m.head.visible = m.hat.visible = lacks != StalkerEntity.NO_HEAD;
        m.rightArm.visible = m.rightSleeve.visible = lacks != StalkerEntity.NO_RIGHT_ARM;
        m.leftArm.visible = m.leftSleeve.visible = lacks != StalkerEntity.NO_LEFT_ARM;
        m.rightLeg.visible = m.rightPants.visible = lacks != StalkerEntity.NO_RIGHT_LEG;
        m.leftLeg.visible = m.leftPants.visible = lacks != StalkerEntity.NO_LEFT_LEG;
        super.render(e, yaw, tickDelta, matrices, consumers, light);
    }

    /** Its name shows as a player's does, but never through a wall. */
    @Override
    protected boolean hasLabel(StalkerEntity e) {
        ClientPlayerEntity me = MinecraftClient.getInstance().player;
        return me != null && MinecraftClient.isHudEnabled() && this.dispatcher.getSquaredDistanceToCamera(e) < 32 * 32 && me.canSee(e);
    }

    /** Made from the default skin whenever the game loads its pictures, so it suits any resource pack. */
    private static final class Skin extends AbstractTexture {
        private static final Identifier FROM = new Identifier("textures/entity/player/wide/steve.png");
        private static final float DARKER = 0.55F;

        @Override
        public void load(ResourceManager manager) throws IOException {
            NativeImage image;
            try (InputStream in = manager.getResourceOrThrow(FROM).getInputStream()) {
                image = NativeImage.read(in);
            }
            int u = Math.max(1, image.getWidth() / 64);
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int c = image.getColor(x, y);
                    int px = x / u, py = y / u;
                    if (py == 12 && (px == 9 || px == 10 || px == 13 || px == 14)) {
                        image.setColor(x, y, 0xFFFFFFFF);
                        continue;
                    }
                    int r = (int) ((c & 255) * DARKER), g = (int) ((c >> 8 & 255) * DARKER), b = (int) ((c >> 16 & 255) * DARKER);
                    image.setColor(x, y, c & 0xFF000000 | b << 16 | g << 8 | r);
                }
            }
            TextureUtil.prepareImage(this.getGlId(), 0, image.getWidth(), image.getHeight());
            image.upload(0, 0, 0, 0, 0, image.getWidth(), image.getHeight(), false, false, false, true);
        }
    }
}
