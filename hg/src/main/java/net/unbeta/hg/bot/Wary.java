package net.unbeta.hg.bot;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.bee.BeeSwarmEntity;
import net.unbeta.content.goldreath.GoldreathEntity;
import net.unbeta.content.haunted.StalkerEntity;
import net.unbeta.content.icehold.Frost;
import net.unbeta.content.taser.Taser;
import net.unbeta.hg.DummyPlayer;

import static net.unbeta.hg.bot.Reaction.Outcome.DONE;
import static net.unbeta.hg.bot.Reaction.Outcome.FAILED;
import static net.unbeta.hg.bot.Reaction.Outcome.RUNNING;
import static net.unbeta.hg.bot.Reaction.Tag.AGGRESSIVE;
import static net.unbeta.hg.bot.Reaction.Tag.FEARFUL;
import static net.unbeta.hg.bot.Reaction.Tag.SOCIAL;
import static net.unbeta.hg.bot.Reaction.Tier.COMBAT;
import static net.unbeta.hg.bot.Reaction.Tier.SURVIVAL;

/**
 * Unbeta's own creatures and dangers, met as a player meets them: with what it knows ({@link Lore})
 * if it has played before, and with a stare and a guess if it hasn't.
 */
final class Wary {

    private Wary() {}

    /** Would it mind having one thing taken? (Armour on, a shield, or anything worth keeping.) */
    static boolean muchToLose(Brain br) {
        DummyPlayer bot = br.bot();
        if (bot.getArmor() > 0 || Kit.shield(bot.getOffHandStack())) return true;
        for (int i = 0; i < 36; i++) if (Keeping.material(bot.getInventory().getStack(i)) >= 3) return true;
        return false;
    }

    /** How much room it gives this creature, knowing what it does. 0: none needed. */
    static double room(Brain br, Entity e) {
        Lore.Topic t = Lore.topic(e);
        if (t == null || !br.lore.knows(t)) return 0;
        return switch (t) {
            case UNLIKE -> muchToLose(br) || br.now() - br.lore.robbedAt < 2400 && br.lore.robbedAgain > 0 ? 9 : 0;
            case FREEZE -> Frost.leather(br.bot()) >= 4 ? 0 : 14;
            case GOLDREATH -> e instanceof GoldreathEntity g && g.isGuide() ? 0 : 22;   // a quiet one only leads the way
            case TAZE -> 13;
            case SERPENT -> 10;
            case SNAIL -> 5;
            default -> 0;
        };
    }

    // ------------------------------------------------------------------ W1 what is that?

    /** Something it has never seen: it stops and looks. Then it goes for a closer look, or backs off. */
    static final class Stare extends Reaction {
        Stare() { super("W1", "What is that?", COMBAT, 8, false, SOCIAL); }
        public Reaction fresh() { return new Stare(); }

        private LivingEntity it;
        private int t, look;
        private boolean curious;

        public boolean trigger(Brain br) {
            it = br.lore.strange(18);
            if (it == null) return false;
            because = "never seen one of those";
            return true;
        }

        public Outcome tick(Brain br) {
            Body b = br.body;
            if (t == 0) {
                br.lore.staredAt(it);
                look = 25 + br.random.nextInt(40);
                curious = br.win() == Traits.Win.LOWER || br.win() == Traits.Win.MIDDLING && br.random.nextInt(3) == 0;
                br.chat(br.pickLine("what is that", "uh", "what's that thing", "??", "is that new"));
            }
            if (it.isRemoved() || it.isDead()) return DONE;
            if (++t < look) {
                b.stopMoving();
                b.lookAt(it.getEyePos());
                return RUNNING;
            }
            if (t > look + 70) return DONE;
            if (!curious) {
                // Backs away, eyes on it.
                b.lookAt(it.getEyePos());
                b.bot.forwardSpeed = -0.6F;
                return br.bot().distanceTo(it) > 14 || t > look + 40 ? DONE : RUNNING;
            }
            if (br.bot().distanceTo(it) < 2.5) {
                b.stopMoving();
                b.lookAt(it.getEyePos());
                return RUNNING;
            }
            return b.walkTo(it.getBlockPos(), 2) == Body.Walk.FAILED ? DONE : RUNNING;
        }
    }

    // ------------------------------------------------------------------ W2 keep clear of it

    static final class KeepClear extends Reaction {
        KeepClear() { super("W2", "Keep clear", COMBAT, 4, true, FEARFUL); }
        public Reaction fresh() { return new KeepClear(); }

        private Entity it;
        private double room;

        public boolean trigger(Brain br) {
            for (Entity e : br.senses.visible()) {
                double r = room(br, e);
                if (r <= 0 || e.squaredDistanceTo(br.bot()) > r * r) continue;
                it = e;
                room = r;
                because = "I know what " + e.getName().getString() + " does";
                return true;
            }
            return false;
        }

        public Outcome tick(Brain br) {
            if (it.isRemoved() || br.bot().distanceTo(it) > room + 4) return DONE;
            br.body.flee(it.getPos());
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ W3 stung

    static final class Stung extends Reaction {
        Stung() { super("W3", "Bees!", SURVIVAL, 14, false, FEARFUL); }
        public Reaction fresh() { return new Stung(); }

        private LivingEntity bees;
        private boolean knew, placed;
        private Notebook.Mark water;
        private int t, torch;

        public boolean trigger(Brain br) {
            if (!(br.bot().getAttacker() instanceof BeeSwarmEntity b) || br.bot().hurtTime < 5) return false;
            bees = b;
            because = "bees are stinging me";
            return true;
        }

        public Outcome tick(Brain br) {
            Body b = br.body;
            if (t++ == 0) {
                knew = br.lore.knows(Lore.Topic.BEES);
                if (!knew) br.chat(br.pickLine("bees", "ow ow ow", "BEES"));
                if (knew) water = br.notebook.nearest(Notebook.Kind.WATER, b.bot.getBlockPos(), 20);
            }
            if (bees.isRemoved() || bees.distanceTo(b.bot) > 26) return DONE;
            if (!knew) {
                // It doesn't know yet that hitting them does nothing.
                if (br.win() == Traits.Win.LOWER && t < 50 && bees.distanceTo(b.bot) < 4) {
                    b.holdBestWeapon();
                    b.aimAt(bees);
                    if (t % 7 == 0) b.bot.swingHand(net.minecraft.util.Hand.MAIN_HAND);
                    return RUNNING;
                }
                b.flee(bees.getPos());
                return RUNNING;
            }
            // They won't come near an open flame.
            if (!placed && torch < 15 && b.has(Moves::litTorch)) {
                torch++;
                b.stopMoving();
                if (b.hold(Moves::litTorch) && b.placeAt(b.bot.getBlockPos().offset(b.bot.getHorizontalFacing()))) placed = true;
                return RUNNING;
            }
            if (placed) {
                b.stopMoving();
                b.lookAt(bees.getPos());
                return t > 160 ? DONE : RUNNING;
            }
            // Nor under water.
            if (water != null) {
                if (b.bot.isTouchingWater()) {
                    b.stopMoving();
                    b.bot.setJumping(false);
                    return t > 200 || b.bot.getAir() < b.bot.getMaxAir() / 2 ? DONE : RUNNING;
                }
                if (b.walkTo(water.pos, 0.6) != Body.Walk.FAILED) return RUNNING;
                water = null;
            }
            b.flee(bees.getPos());
            return RUNNING;
        }
    }

    /** Someone who knows bees walks past them, never runs: running into a swarm is what sets them off. */
    static boolean mindingBees(Brain br) {
        if (!br.lore.knows(Lore.Topic.BEES)) return false;
        for (BeeSwarmEntity s : br.senses.visible(BeeSwarmEntity.class)) {
            if (s.squaredDistanceTo(br.bot()) < 36) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ W4 get it back

    static final class GetItBack extends Reaction {
        GetItBack() { super("W4", "Get my things back", COMBAT, 20, false, AGGRESSIVE); }
        public Reaction fresh() { return new GetItBack(); }

        private LivingEntity thief;

        public boolean trigger(Brain br) {
            thief = br.lore.thief;
            if (thief == null || br.now() - br.lore.robbedAt > 900 || !br.senses.sees(thief) || thief.distanceTo(br.bot()) > 16) return false;
            // Swallowed again for its trouble: sooner or later anyone lets it go.
            if (br.lore.robbedAgain > (br.win() == Traits.Win.LOWER ? 1 : 0)) return false;
            if (br.win() != Traits.Win.LOWER && (br.bot().getHealth() <= br.retreatHealth() || !Fight.winning(br, thief))) return false;
            because = "it has something of mine";
            return true;
        }

        public Outcome tick(Brain br) {
            if (br.win() != Traits.Win.LOWER && br.bot().getHealth() <= br.retreatHealth()) return FAILED;
            return Fight.melee(br, thief) ? DONE : RUNNING;
        }
    }

    // ------------------------------------------------------------------ W5 a Stalker

    /** It hurts no one, it only takes hold of you: a knock and it's gone, and it won't move while it's watched. */
    static final class Stalker extends Reaction {
        Stalker() { super("W5", "Deal with a Stalker", COMBAT, 4, true); }
        public Reaction fresh() { return new Stalker(); }

        private StalkerEntity it;

        public boolean trigger(Brain br) {
            if (!br.lore.knows(Lore.Topic.STALKER)) return false;
            for (StalkerEntity s : br.senses.visible(StalkerEntity.class)) {
                if (s.distanceTo(br.bot()) > 6) continue;
                it = s;
                because = "a Stalker's close enough to grab me";
                return true;
            }
            return false;
        }

        public Outcome tick(Brain br) {
            if (it.isRemoved()) return DONE;
            if (br.win() != Traits.Win.HIGHER) return br.body.attack(it) ? DONE : RUNNING;
            br.body.lookAt(it.getEyePos());
            br.bot().forwardSpeed = -0.5F;
            return it.distanceTo(br.bot()) > 9 ? DONE : RUNNING;
        }
    }

    // ------------------------------------------------------------------ W6 freezing water

    static final class Freezing extends Reaction {
        Freezing() { super("W6", "Freezing water", SURVIVAL, 14, false, FEARFUL); }
        public Reaction fresh() { return new Freezing(); }

        private BlockPos shore;
        private int dry;

        public boolean trigger(Brain br) {
            DummyPlayer bot = br.bot();
            // Frost creeping in round the screen: those who know it get out at once, others when it hurts.
            int at = br.lore.knows(Lore.Topic.COLD) ? 15 : bot.getMinFreezeDamageTicks();
            if (!bot.isTouchingWater() || bot.getFrozenTicks() < at) return false;
            because = "this water is freezing me";
            br.body.strikeOffGoal();          // whatever it was after across there can wait
            return true;
        }

        public Outcome tick(Brain br) {
            DummyPlayer bot = br.bot();
            if (!bot.isTouchingWater()) {
                // Out: well back from the edge, and it waits for the frost to go before it does anything else.
                if (dry++ == 0) bot.setJumping(false);
                if (bot.getFrozenTicks() <= 0 || dry > 160) return DONE;
                Notebook.Mark water = br.notebook.nearest(Notebook.Kind.WATER, bot.getBlockPos(), 6);
                if (water != null && dry < 50) br.body.flee(Vec3d.ofCenter(water.pos));
                else br.body.stopMoving();
                return RUNNING;
            }
            if (shore == null) shore = br.lastSafe == null ? bot.getBlockPos() : br.lastSafe;
            if (br.body.walkTo(shore, 0.8) == Body.Walk.FAILED) br.body.steer(Vec3d.ofBottomCenter(shore), true);
            bot.setJumping(true);
            return RUNNING;
        }

        public void stopped(Brain br) {
            br.bot().setJumping(false);
        }
    }

    // ------------------------------------------------------------------ W7 someone with a Taser

    static boolean holdsTaser(PlayerEntity p) {
        return p.getMainHandStack().isOf(Taser.TASER) || p.getOffHandStack().isOf(Taser.TASER);
    }

    /** Its darts reach 12 blocks, and being stunned in front of someone with a sword is the end of you. */
    static final class TaserAhead extends Reaction {
        TaserAhead() { super("W7", "They have a Taser", COMBAT, 4, true, FEARFUL); }
        public Reaction fresh() { return new TaserAhead(); }

        private PlayerEntity foe;

        public boolean trigger(Brain br) {
            if (!br.lore.knows(Lore.Topic.TASER) || Fight.hasBow(br.body) || Kit.chargedTaser(br.body)) return false;
            boolean justStunned = br.now() - br.lore.stunnedAt < 60;
            if (br.win() == Traits.Win.LOWER && !justStunned) return false;      // rushes them anyway
            for (PlayerEntity p : Combat.foes(br, 13)) {
                if (!holdsTaser(p)) continue;
                foe = p;
                because = p.getName().getString() + " has a Taser";
                return true;
            }
            return false;
        }

        public Outcome tick(Brain br) {
            if (foe.isDead() || foe.distanceTo(br.bot()) > 16) return DONE;
            br.body.flee(foe.getPos());
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ W8 an ordinary monster

    /** A zombie, a spider, a skeleton coming at it: fight it if that looks winnable, else get away. */
    static final class Monsters extends Reaction {
        Monsters() { super("W8", "Fight a monster", COMBAT, 12, false, AGGRESSIVE); }
        public Reaction fresh() { return new Monsters(); }

        private LivingEntity it;

        public boolean trigger(Brain br) {
            double best = 49;
            for (Entity e : br.senses.visible()) {
                if (!(e instanceof Monster) || !(e instanceof LivingEntity le) || le.isDead()) continue;
                if (e instanceof CreeperEntity || e instanceof EndermanEntity) continue;
                Lore.Topic t = Lore.topic(e);
                if (t != null && (br.lore.knows(t) || br.win() != Traits.Win.LOWER)) continue;
                if (Math.abs(e.getY() - br.bot().getY()) > 3) continue;
                double d = e.squaredDistanceTo(br.bot());
                if (d < best) {
                    best = d;
                    it = le;
                }
            }
            if (it == null || br.bot().getHealth() <= br.retreatHealth()) return false;
            because = it.getName().getString() + " is coming at me";
            return true;
        }

        public Outcome tick(Brain br) {
            if (br.bot().getHealth() <= br.retreatHealth()) return FAILED;
            if (it.distanceTo(br.bot()) > 12) return DONE;
            if (!Fight.winning(br, it)) {
                br.body.flee(it.getPos());
                return RUNNING;
            }
            return Fight.melee(br, it) ? DONE : RUNNING;
        }
    }

    // ------------------------------------------------------------------ W9 shield up

    /** An archer drawing on it: shield up, and toward them. */
    static final class ShieldUp extends Reaction {
        ShieldUp() { super("W9", "Shield up", SURVIVAL, 2, true); }
        public Reaction fresh() { return new ShieldUp(); }

        private LivingEntity archer;

        public boolean trigger(Brain br) {
            if (br.lore.novice() || !Kit.shield(br.bot().getOffHandStack())) return false;
            for (Entity e : br.senses.visible()) {
                if (!br.isFoe(e) || e.squaredDistanceTo(br.bot()) > 18 * 18 || e.squaredDistanceTo(br.bot()) < 9) continue;
                LivingEntity le = (LivingEntity) e;
                ItemStack held = le.getMainHandStack();
                if (!(held.getItem() instanceof net.minecraft.item.BowItem) || !le.isUsingItem()) continue;
                Vec3d to = br.bot().getEyePos().subtract(le.getEyePos()).normalize();
                if (to.dotProduct(le.getRotationVec(1F)) < 0.9) continue;
                archer = le;
                because = le.getName().getString() + " is drawing a bow on me";
                return true;
            }
            return false;
        }

        public Outcome tick(Brain br) {
            if (archer.isDead() || archer.isRemoved()) return DONE;
            br.body.lookAt(archer.getEyePos());
            Kit.raiseShield(br.body);
            br.bot().forwardSpeed = 0.25F;
            return RUNNING;
        }
    }
}
