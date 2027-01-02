package net.unbeta.hg.bot;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.haunted.BloodTotem;
import net.unbeta.content.specs.Enderspecs;
import net.unbeta.content.taser.Taser;
import net.unbeta.hg.DummyPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static net.unbeta.hg.bot.Reaction.Outcome.DONE;
import static net.unbeta.hg.bot.Reaction.Outcome.FAILED;
import static net.unbeta.hg.bot.Reaction.Outcome.RUNNING;
import static net.unbeta.hg.bot.Reaction.Tag.AGGRESSIVE;
import static net.unbeta.hg.bot.Reaction.Tag.CRAFTING;
import static net.unbeta.hg.bot.Reaction.Tier.COMBAT;
import static net.unbeta.hg.bot.Reaction.Tier.NEED;

/**
 * What it carries and why: what its iron is for, what it wears and holds in its other hand, and the
 * two weapons that aren't swords (a bucket of lava, and a Taser).
 */
final class Kit {

    private Kit() {}

    // ------------------------------------------------------------------ what iron is for

    /** A reason to want iron. A round is 45 minutes: nobody wants it for its own sake. */
    enum Iron {
        SWORD("an iron sword", 2), ARMOUR("iron armour", 4), LAVA("a lava bucket to fight with", 3),
        SHIELD("a shield", 1), PICK("an iron pick", 3);

        final String label;
        final int cost;

        Iron(String label, int cost) {
            this.label = label;
            this.cost = cost;
        }
    }

    /** What it means to make of its iron, in order: partly its Keep Method, partly just its own idea. */
    static List<Iron> ironPlan(Brain br) {
        if (br.ironPlan != null) return br.ironPlan;
        List<Iron> rest = new ArrayList<>(List.of(Iron.SWORD, Iron.ARMOUR, Iron.LAVA, Iron.SHIELD));
        Collections.shuffle(rest, br.random);
        // Out of habit from the ordinary game, someone new may well make a pick first. Here a wood one mines any ore.
        if (br.lore.novice() && br.random.nextInt(2) == 0) rest.add(0, Iron.PICK);
        else rest.add(Iron.PICK);
        Iron[] first = switch (br.traits().keep()) {
            case IRONCLAD -> new Iron[]{Iron.ARMOUR, Iron.SWORD, Iron.SHIELD};
            case BULWARK -> new Iron[]{Iron.SHIELD, Iron.ARMOUR};
            case DUELIST -> new Iron[]{Iron.SWORD, Iron.SHIELD};
            case BUCKETEER -> new Iron[]{Iron.LAVA};
            case SPELUNKER, BUILDER -> new Iron[]{Iron.PICK};
            case ELECTRICIAN -> new Iron[]{Iron.SWORD};
            default -> new Iron[0];
        };
        for (int i = first.length - 1; i >= 0; i--) {
            rest.remove(first[i]);
            rest.add(0, first[i]);
        }
        return br.ironPlan = rest;
    }

    private static boolean met(Brain br, Iron i) {
        Body b = br.body;
        return switch (i) {
            case SWORD -> b.has(s -> s.isOf(Items.IRON_SWORD) || s.isOf(Items.DIAMOND_SWORD));
            case SHIELD -> shield(b.bot.getOffHandStack()) || b.has(Kit::shield);
            case PICK -> Know.ironPick(b);
            case LAVA -> b.has(s -> s.isOf(Items.BUCKET) || s.isOf(Items.LAVA_BUCKET) || s.isOf(Items.WATER_BUCKET));
            case ARMOUR -> {
                for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    if (Needs.Armour.protection(b.bot.getEquippedStack(slot)) < ironProtection(slot)) yield false;
                }
                yield true;
            }
        };
    }

    private static int ironProtection(EquipmentSlot slot) {
        return switch (slot) {
            case CHEST -> 6;
            case LEGS -> 5;
            default -> 2;
        };
    }

    /** What its next iron is for, or null when it has all it wanted. */
    static Iron nextIron(Brain br) {
        for (Iron i : ironPlan(br)) if (!met(br, i)) return i;
        return null;
    }

    static int iron(Body b) {
        return b.count(Items.IRON_INGOT) + b.count(Items.RAW_IRON);
    }

    /** Diamonds are for one thing in a round this short: a sword. */
    static boolean wantsDiamonds(Brain br) {
        return !br.body.has(s -> s.isOf(Items.DIAMOND_SWORD)) && br.body.count(Items.DIAMOND) < 2;
    }

    // ------------------------------------------------------------------ worn and carried

    static boolean shield(ItemStack s) {
        return s.isOf(Items.SHIELD);
    }

    static void raiseShield(Body b) {
        if (shield(b.bot.getOffHandStack()) && !b.bot.isUsingItem()) b.bot.setCurrentHand(Hand.OFF_HAND);
    }

    static void lowerShield(Body b) {
        if (b.bot.isUsingItem() && shield(b.bot.getActiveItem())) b.bot.clearActiveItem();
    }

    /**
     * Habits, no Reaction needed: puts on better armour than it's wearing, and keeps the right thing
     * in its other hand (a Blood Totem when it's nearly dead, if it knows what that is; else a shield).
     */
    static void habits(Brain br, boolean busy) {
        DummyPlayer bot = br.bot();
        if (bot.age % 20 != 7 || bot.isUsingItem() || bot.hasVehicle()) return;
        Body b = br.body;
        ItemStack off = bot.getOffHandStack();
        if (!(br.current() instanceof UseTaser) && off.isOf(Taser.TASER)) {
            int empty = -1;
            for (int i = 0; i < 36; i++) if (bot.getInventory().getStack(i).isEmpty()) empty = i;
            if (empty >= 0) b.toOffhand(empty);
            return;
        }
        boolean knows = br.lore.knows(Lore.Topic.STRONGHOLD);
        int totem = knows && bot.getHealth() <= 10 ? b.slot(s -> s.isOf(BloodTotem.ITEM)) : -1;
        if (totem >= 0 && !off.isOf(BloodTotem.ITEM)) {
            b.toOffhand(totem);
            return;
        }
        boolean needsLight = Moves.litLight(off) && br.world().getLightLevel(bot.getBlockPos()) <= 9;
        if (!shield(off) && !off.isOf(BloodTotem.ITEM) && !needsLight && !(br.current() instanceof UseTaser)) {
            int sh = b.slot(Kit::shield);
            if (sh >= 0) {
                b.toOffhand(sh);
                return;
            }
        }
        if (busy) return;
        for (int i = 0; i < 36; i++) {
            ItemStack s = bot.getInventory().getStack(i);
            if (!(s.getItem() instanceof ArmorItem a)) continue;
            ItemStack worn = bot.getEquippedStack(a.getSlotType());
            // Enderspecs blind you by day: they're for the dark.
            if (s.isOf(Enderspecs.ITEM)) {
                if (!knows || !worn.isEmpty() || !Survival.Dark.dark(br)) continue;
            } else if (Needs.Armour.protection(s) <= Needs.Armour.protection(worn)) {
                continue;
            }
            b.holdSlot(i);
            b.useHeld();
            return;
        }
    }

    // ------------------------------------------------------------------ N6c a diamond sword

    static final class DiamondSword extends Reaction {
        DiamondSword() { super("N6c", "Make a diamond sword", NEED, 20, false, CRAFTING); }
        public Reaction fresh() { return new DiamondSword(); }

        private final Orders.Craft c = new Orders.Craft(Items.DIAMOND_SWORD);

        public boolean trigger(Brain br) {
            if (br.body.count(Items.DIAMOND) < 2 || br.body.has(s -> s.isOf(Items.DIAMOND_SWORD))) return false;
            if (Crafting.plan(br.bot(), Items.DIAMOND_SWORD, Moves.tableAt(br, 16)) == null) return false;
            because = "two diamonds: a sword";
            return true;
        }

        public Outcome tick(Brain br) {
            return Needs.craft(br, c);
        }
    }

    // ------------------------------------------------------------------ N33 fill a bucket with lava

    static boolean wantsLava(Brain br) {
        if (br.body.has(Moves::lavaBucket)) return false;
        if (br.traits().keep() == Traits.Keep.BUCKETEER) return true;
        List<Iron> plan = ironPlan(br);
        return plan.indexOf(Iron.LAVA) < 2;
    }

    static final class FillLava extends Reaction {
        FillLava() { super("N33", "Fill a bucket with lava", NEED, 45, false); }
        public Reaction fresh() { return new FillLava(); }

        private Notebook.Mark lava;
        private int tries;

        public boolean trigger(Brain br) {
            // An iron bucket: lava burns through wood and copper ones in seconds.
            if (!br.body.has(s -> s.isOf(Items.BUCKET)) || !wantsLava(br)) return false;
            lava = br.notebook.nearest(Notebook.Kind.LAVA, br.bot().getBlockPos(), 48);
            if (lava == null) return false;
            because = "a bucket of lava is as good as a sword";
            return true;
        }

        public Outcome tick(Brain br) {
            Body b = br.body;
            if (b.has(Moves::lavaBucket)) return DONE;
            if (!Moves.stillThere(br, lava)) return FAILED;
            if (b.bot.getEyePos().distanceTo(Vec3d.ofCenter(lava.pos)) > 4.2) {
                return b.walkTo(lava.pos, 3.2) == Body.Walk.FAILED ? FAILED : RUNNING;
            }
            b.stopMoving();
            b.hold(Items.BUCKET);
            if (b.lookAt(Vec3d.ofCenter(lava.pos).add(0, 0.35, 0))) {
                b.useHeld();
                if (++tries > 6) return FAILED;
            }
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ C14 lava at their feet

    /** Lava under someone who's close, and straight back out of its way. The practised take it back up after. */
    static final class LavaAttack extends Reaction {
        LavaAttack() { super("C14", "Lava at their feet", COMBAT, 9, false, AGGRESSIVE); }
        public Reaction fresh() { return new LavaAttack(); }

        private PlayerEntity foe;
        private BlockPos poured;
        private int t, since, scoops;

        public boolean committed() {
            return since < 40;
        }

        public boolean trigger(Brain br) {
            if (!br.body.has(Moves::lavaBucket) || br.bot().isOnFire()) return false;
            if (br.traits().play() == Traits.Play.TORTOISE && !br.terminator() && br.bot().hurtTime == 0) return false;
            for (PlayerEntity p : Combat.foes(br, 4.4)) {
                double d = p.distanceTo(br.bot());
                if (d < 2.2 || p.isOnFire() || p.isTouchingWater() || !p.isOnGround()) continue;
                foe = p;
                because = p.getName().getString() + " is close enough for my lava";
                return true;
            }
            return false;
        }

        public Outcome tick(Brain br) {
            Body b = br.body;
            if (poured == null) {
                double d = foe.distanceTo(b.bot);
                if (++t > 30 || d > 5 || foe.isDead()) return FAILED;
                if (!b.hold(Moves::lavaBucket)) return FAILED;
                b.stopMoving();
                if (d < 2) b.bot.forwardSpeed = -0.8F;
                if (b.lookAt(foe.getPos()) && d >= 1.8) {
                    BlockPos at = foe.getBlockPos();
                    if (b.useHeld()) {
                        poured = at;
                        b.bot.swingHand(Hand.MAIN_HAND);
                        br.notebook.fought.put(foe.getUuid(), br.now());
                    }
                }
                return RUNNING;
            }
            if (++since < 40) {
                b.flee(Vec3d.ofCenter(poured));
                return RUNNING;
            }
            if (br.lore.novice() || !b.has(s -> s.isOf(Items.BUCKET)) || scoops > 3 || br.nearestFoe(4) != null) return DONE;
            // Its lava back: the source is where it poured it, give or take a block.
            BlockPos src = null;
            for (BlockPos p : BlockPos.iterate(poured.add(-1, -1, -1), poured.add(1, 1, 1))) {
                if (Senses.classify(br.world(), p, br.world().getBlockState(p)) == Notebook.Kind.LAVA) src = p.toImmutable();
            }
            if (src == null) return DONE;
            if (b.bot.getEyePos().distanceTo(Vec3d.ofCenter(src)) > 4.2) return b.walkTo(src, 3.4) == Body.Walk.FAILED ? DONE : RUNNING;
            b.stopMoving();
            b.hold(Items.BUCKET);
            if (b.lookAt(Vec3d.ofCenter(src).add(0, 0.3, 0))) {
                b.useHeld();
                scoops++;
            }
            return b.has(Moves::lavaBucket) ? DONE : RUNNING;
        }
    }

    // ------------------------------------------------------------------ C15 the Taser

    static boolean charged(ItemStack s) {
        return s.isOf(Taser.TASER) && s.getDamage() < s.getMaxDamage() - 60;
    }

    static boolean chargedTaser(Body b) {
        return b.has(Kit::charged) || charged(b.bot.getOffHandStack());
    }

    /**
     * Darts into someone, then the sword. Those who know it fire it from their other hand, so the line
     * holds while they swing, and stay an arm's length off: touch someone who's stunned and you're
     * stunned too. Someone new fires it like a bow and runs up to them, and finds that out.
     */
    static final class UseTaser extends Reaction {
        UseTaser() { super("C15", "Tase them", COMBAT, 14, false, AGGRESSIVE); }
        public Reaction fresh() { return new UseTaser(); }

        private PlayerEntity foe;
        private boolean knows, on;
        private int t, shots;

        public boolean trigger(Brain br) {
            if (!chargedTaser(br.body) || br.bot().isTouchingWater()) return false;
            if (br.traits().play() == Traits.Play.TORTOISE && !br.terminator() && br.bot().hurtTime == 0) return false;
            for (PlayerEntity p : Combat.foes(br, 10)) {
                if (p.isTouchingWater() || p.distanceTo(br.bot()) < 2.5) continue;
                foe = p;
                because = p.getName().getString() + " is in reach of my Taser";
                return true;
            }
            return false;
        }

        public boolean committed() {
            return on;
        }

        private Hand hand() {
            return knows ? Hand.OFF_HAND : Hand.MAIN_HAND;
        }

        public Outcome tick(Brain br) {
            Body b = br.body;
            DummyPlayer bot = b.bot;
            if (t++ == 0) knows = br.lore.knows(Lore.Topic.TASER) || br.traits().keep() == Traits.Keep.ELECTRICIAN;
            if (foe.isDead() || foe.isRemoved()) return DONE;
            double d = foe.distanceTo(bot);
            if (!on) {
                if (d > 12 || shots > 2 || !br.senses.sees(foe)) return FAILED;
                if (knows && !bot.getOffHandStack().isOf(Taser.TASER)) b.toOffhand(b.slot(Kit::charged));
                if (!knows && !b.hold(Kit::charged)) return FAILED;
                b.stopMoving();
                if (b.aimAt(foe) && b.gaze.onTarget(foe, d) && t % 5 == 0) {
                    bot.interactionManager.interactItem(bot, br.world(), bot.getStackInHand(hand()), hand());
                    shots++;
                    br.notebook.fought.put(foe.getUuid(), br.now());
                    on = true;
                    t = 1;
                }
                return RUNNING;
            }
            // Its darts caught if they've stopped dead and started shaking.
            if (t > 4 && !Taser.isStunned(foe)) {
                on = false;
                if (shots > 2) return FAILED;
                return RUNNING;
            }
            if (!knows) {
                b.aimAt(foe);
                if (d > 1.0) b.steer(foe.getPos(), false);
                if (d < 3 && t % 8 == 0) bot.attack(foe);
                return RUNNING;
            }
            b.holdBestWeapon();
            b.aimAt(foe);
            bot.sidewaysSpeed = 0F;
            bot.setSprinting(false);
            bot.setJumping(false);
            bot.forwardSpeed = d > 2.9 ? 0.6F : d < 2.3 ? -0.6F : 0F;
            if (d < 3.1 && bot.getAttackCooldownProgress(0.5F) >= 0.95F && b.gaze.onTarget(foe, d)) {
                bot.swingHand(Hand.MAIN_HAND);
                bot.attack(foe);
                br.notebook.hits.merge(foe.getUuid(), 1, Integer::sum);
            }
            return RUNNING;
        }

        public void stopped(Brain br) {
            DummyPlayer bot = br.bot();
            if (on && !foe.isDead() && Taser.isStunned(foe) && bot.getStackInHand(hand()).isOf(Taser.TASER)) {
                bot.interactionManager.interactItem(bot, br.world(), bot.getStackInHand(hand()), hand());   // lets go
            }
        }
    }

    /** A flat Taser and redstone dust on it: a fresh battery. */
    static final class Recharge extends Reaction {
        Recharge() { super("N34", "Recharge my Taser", NEED, 4, false, CRAFTING); }
        public Reaction fresh() { return new Recharge(); }

        private int t;

        private static boolean low(ItemStack s) {
            return s.isOf(Taser.TASER) && s.getDamage() > s.getMaxDamage() / 2;
        }

        public boolean trigger(Brain br) {
            if (br.body.count(Items.REDSTONE) == 0 || !br.body.has(Recharge::low)) return false;
            because = "my Taser's running low, and I have redstone";
            return true;
        }

        public Outcome tick(Brain br) {
            Body b = br.body;
            b.stopMoving();
            b.lookAt(b.bot.getEyePos().add(b.bot.getRotationVector().multiply(1, 0, 1)).add(0, -1.2, 0));
            if (++t < BotConfig.get().craftTicks) return RUNNING;
            PlayerInventory inv = b.bot.getInventory();
            int taser = b.slot(Recharge::low), dust = b.slot(s -> s.isOf(Items.REDSTONE));
            if (taser < 0 || dust < 0) return FAILED;
            Item item = inv.getStack(taser).getItem();
            inv.getStack(dust).decrement(1);
            inv.setStack(taser, new ItemStack(item));
            b.bot.swingHand(Hand.MAIN_HAND);
            return DONE;
        }
    }
}
