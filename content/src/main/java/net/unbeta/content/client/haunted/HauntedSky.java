package net.unbeta.content.client.haunted;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.haunted.BloodTotem;
import net.unbeta.content.haunted.HauntedArea;
import net.unbeta.content.haunted.HauntedVillages;
import net.unbeta.content.haunted.StalkerEntity;

/**
 * What a Haunted Village does to the world as you come near: the sky goes red by day, maroon at dusk and dawn, and
 * pitch black at night, with no sun, moon, stars or clouds; its water turns maroon and its grass and leaves yellow, as if dead.
 */
public final class HauntedSky {

    private HauntedSky() {}

    /** The village nearby (the server says which); the last one, while it fades. */
    private static volatile HauntedArea area;
    private static boolean near;
    private static float now, before;
    /** How far the grass and water of the ground drawn has turned, in steps (each means drawing it afresh). */
    private static final int STEPS = 4;
    private static volatile int step;

    public static void register() {
        EntityRendererRegistry.register(StalkerEntity.TYPE, StalkerRenderer::new);
        ParticleFactoryRegistry.getInstance().register(BloodTotem.PARTICLE, BloodTotemParticle.Factory::new);
        ClientPlayNetworking.registerGlobalReceiver(HauntedVillages.NEARBY, (client, handler, buf, sender) -> {
            HauntedArea told = buf.readBoolean() ? new HauntedArea(buf.readInt(), buf.readInt(), buf.readIntArray()) : null;
            client.execute(() -> {
                if (told != null && !told.equals(area)) {
                    turn(client, 0);
                    area = told;
                }
                near = told != null;
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(BloodTotem.USED, (client, handler, buf, sender) -> {
            int id = buf.readVarInt();
            client.execute(() -> {
                Entity e = client.world == null ? null : client.world.getEntityById(id);
                if (e == null) return;
                client.particleManager.addEmitter(e, BloodTotem.PARTICLE, 30);
                client.world.playSound(e.getX(), e.getY(), e.getZ(), SoundEvents.ITEM_TOTEM_USE, e.getSoundCategory(), 1.0F, 1.0F, false);
                if (e == client.player) client.gameRenderer.showFloatingItem(new ItemStack(BloodTotem.ITEM));
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(HauntedSky::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(HauntedSky::forget));
    }

    private static void forget() {
        area = null;
        near = false;
        now = before = 0;
        step = 0;
    }

    private static void tick(MinecraftClient client) {
        before = now;
        if (client.world == null || client.player == null) {
            if (area != null) forget();
            return;
        }
        HauntedArea a = area;
        if (a == null) return;
        Vec3d at = client.gameRenderer.getCamera().getPos();
        float want = near ? a.strength(at.x, at.y, at.z) : 0;
        now += MathHelper.clamp(want - now, -0.02F, 0.02F);
        // The ground turns with the sky, a step at a time, and only back once well clear.
        float ground = near ? MathHelper.clamp(1.15F - (float) a.outside(at.x, at.z) / (HauntedArea.FADE + 4), 0, 1) * (a.height(at.y) > 0 ? 1 : 0) : 0;
        int to = MathHelper.ceil(ground * STEPS);
        if (to > step || to < step && ground * STEPS < step - 1.3F || ground == 0 && step > 0) turn(client, to);
        if (!near && now <= 0 && step == 0) area = null;
    }

    private static void turn(MinecraftClient client, int to) {
        HauntedArea a = area;
        if (step == to) return;
        step = to;
        if (a == null || client.worldRenderer == null) return;
        int f = SPREAD;
        int[] b = a.bounds();
        client.worldRenderer.scheduleBlockRenders(b[0] - f, a.minY() - LOWER, b[1] - f, b[2] + f, a.maxY() + UPPER, b[3] + f);
    }

    /** 0..1: how strongly the sky is the village's. */
    public static float strength(float tickDelta) {
        return MathHelper.lerp(tickDelta, before, now);
    }

    // ------------------------------------------------------------------ colours

    private static final Vec3d DAY_SKY = new Vec3d(0.50, 0.0, 0.0), DAY_LOW = new Vec3d(0.78, 0.0, 0.0);
    private static final Vec3d DUSK_SKY = new Vec3d(0.17, 0.0, 0.03), DUSK_LOW = new Vec3d(0.30, 0.0, 0.05);

    /** Its sky now: overhead, or low (the horizon, and the haze over far ground). */
    public static Vec3d sky(ClientWorld world, float tickDelta, boolean low) {
        // 1 at noon, 0 with the sun on the horizon, -1 at midnight.
        float sun = MathHelper.cos(world.getSkyAngle(tickDelta) * (float) (Math.PI * 2));
        Vec3d day = low ? DAY_LOW : DAY_SKY, dusk = low ? DUSK_LOW : DUSK_SKY;
        if (sun > 0.08F) return dusk.lerp(day, smooth((sun - 0.08F) / 0.42F));
        return Vec3d.ZERO.lerp(dusk, smooth((sun + 0.30F) / 0.25F));
    }

    private static double smooth(float t) {
        t = MathHelper.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static final int GRASS = 0xBE942A, WATER = 0x6E0620;
    private static final int LOWER = 24, UPPER = 24;
    /** Blocks past the village the dead grass reaches, thinning out. */
    private static final int SPREAD = 24;

    /** The colour of the grass or the water of this block (asked while drawing the ground, on any thread). */
    public static int tint(int colour, BlockPos pos, boolean water) {
        HauntedArea a = area;
        int s = step;
        if (a == null || s == 0) return colour;
        if (pos.getY() < a.minY() - LOWER || pos.getY() > a.maxY() + UPPER) return colour;
        float t = (float) (1 - a.outside(pos.getX() + 0.5, pos.getZ() + 0.5) / SPREAD) * 1.25F;
        t = MathHelper.clamp(t, 0, 1) * s / STEPS;
        if (t <= 0) return colour;
        int to = water ? WATER : GRASS, out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            out |= (int) MathHelper.lerp(t, colour >> shift & 255, to >> shift & 255) << shift;
        }
        return out;
    }
}
