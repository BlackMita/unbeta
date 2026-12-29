package net.unbeta.content.client.icehold;

import com.mojang.blaze3d.platform.TextureUtil;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;

/** One of the game's own pictures turned to ice as it is loaded (so it suits any resource pack): dark to deep blue, light to white. */
public final class IcedTexture extends AbstractTexture {

    /** Copper's colours, for a Taze. */
    public static final int[][] COPPER = {{58, 22, 18}, {128, 58, 38}, {193, 104, 66}, {232, 150, 108}, {255, 212, 176}};
    private static final int[][] ICE = {{24, 52, 112}, {74, 128, 210}, {138, 190, 246}, {206, 232, 255}, {250, 254, 255}};
    private final Identifier from;
    private final int[][] SCALE;

    IcedTexture(Identifier from) {
        this(from, ICE);
    }

    /** ... or to other colours, from the darkest to the lightest. */
    public IcedTexture(Identifier from, int[][] scale) {
        this.from = from;
        this.SCALE = scale;
    }

    @Override
    public void load(ResourceManager manager) throws IOException {
        NativeImage image;
        try (InputStream in = manager.getResourceOrThrow(this.from).getInputStream()) {
            image = NativeImage.read(in);
        }
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int c = image.getColor(x, y);
                if (c >>> 24 == 0) continue;
                float light = ((c & 255) * 0.35F + (c >> 8 & 255) * 0.5F + (c >> 16 & 255) * 0.15F) / 255F * 1.15F * (SCALE.length - 1);
                int i = Math.min(SCALE.length - 2, (int) light);
                float t = Math.min(1, light - i);
                int out = c & 0xFF000000;
                for (int k = 0; k < 3; k++) out |= (int) (SCALE[i][k] + (SCALE[i + 1][k] - SCALE[i][k]) * t) << k * 8;
                image.setColor(x, y, out);
            }
        }
        TextureUtil.prepareImage(this.getGlId(), 0, image.getWidth(), image.getHeight());
        image.upload(0, 0, 0, 0, 0, image.getWidth(), image.getHeight(), false, false, false, true);
    }
}
