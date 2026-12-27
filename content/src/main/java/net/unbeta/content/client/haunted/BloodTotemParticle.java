package net.unbeta.content.client.haunted;

import net.minecraft.client.particle.AnimatedParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.DefaultParticleType;

/** The burst of a Blood Totem: as a Totem of Undying's, in reds. */
public class BloodTotemParticle extends AnimatedParticle {

    BloodTotemParticle(ClientWorld world, double x, double y, double z, double vx, double vy, double vz, SpriteProvider sprites) {
        super(world, x, y, z, sprites, 1.25F);
        this.velocityMultiplier = 0.6F;
        this.velocityX = vx;
        this.velocityY = vy;
        this.velocityZ = vz;
        this.scale *= 0.75F;
        this.maxAge = 60 + this.random.nextInt(12);
        this.setSpriteForAge(sprites);
        float dark = this.random.nextFloat();
        if (this.random.nextInt(4) == 0) this.setColor(0.85F + dark * 0.15F, 0.15F + dark * 0.2F, 0.1F);
        else this.setColor(0.35F + dark * 0.4F, 0.0F, dark * 0.05F);
    }

    public static class Factory implements ParticleFactory<DefaultParticleType> {
        private final SpriteProvider sprites;

        public Factory(SpriteProvider sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(DefaultParticleType type, ClientWorld world, double x, double y, double z, double vx, double vy, double vz) {
            return new BloodTotemParticle(world, x, y, z, vx, vy, vz, this.sprites);
        }
    }
}
