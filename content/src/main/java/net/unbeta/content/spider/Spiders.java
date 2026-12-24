package net.unbeta.content.spider;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;

/** Big spiders spit webs now and then at what they're after. */
public final class Spiders {

    private Spiders() {}

    public static EntityType<SpiderSpitEntity> SPIT;
    public static SpitWebBlock SPIT_WEB;

    /** Chance each tick, while after something in sight 3 to 14 blocks off: about once every 10 seconds. */
    public static final int SPIT_ODDS = 200;

    public static void register() {
        SPIT = Registry.register(Registries.ENTITY_TYPE, new Identifier("unbeta-content", "spider_spit"),
                FabricEntityTypeBuilder.<SpiderSpitEntity>create(SpawnGroup.MISC, SpiderSpitEntity::new)
                        .dimensions(EntityDimensions.fixed(0.3F, 0.3F)).trackRangeChunks(4).trackedUpdateRate(10).build());
        SPIT_WEB = Registry.register(Registries.BLOCK, new Identifier("unbeta-content", "spit_web"),
                new SpitWebBlock(AbstractBlock.Settings.copy(Blocks.COBWEB).dropsNothing()));
    }

    /** Called each tick for every spider (SpiderBeeHuntMixin). Only big spiders spit, not cave spiders. */
    public static void maybeSpit(SpiderEntity spider) {
        if (spider.getWorld().isClient || spider.getType() != EntityType.SPIDER || !spider.isAlive()) return;
        LivingEntity target = spider.getTarget();
        if (target == null || !target.isAlive() || spider.getRandom().nextInt(Integer.getInteger("unbeta.spitodds", SPIT_ODDS)) != 0) return;
        double d = spider.distanceTo(target);
        if (d < 3 || d > 14 || !spider.canSee(target)) return;
        SpiderSpitEntity spit = new SpiderSpitEntity(spider.getWorld(), spider);
        spit.setPosition(spider.getX(), spider.getEyeY() - 0.1, spider.getZ());
        double dx = target.getX() - spider.getX();
        double dy = target.getBodyY(0.3333) - spit.getY();
        double dz = target.getZ() - spider.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        spit.setVelocity(dx, dy + flat * 0.12, dz, 1.3F, 6.0F);
        spider.getWorld().spawnEntity(spit);
        if (Boolean.getBoolean("unbeta.beedebug")) org.slf4j.LoggerFactory.getLogger("unbeta-spider").info("spider spits at {} from {}", target.getName().getString(), spider.getPos());
        spider.playSound(SoundEvents.ENTITY_LLAMA_SPIT, 1.0F, 0.6F + spider.getRandom().nextFloat() * 0.2F);
    }
}
