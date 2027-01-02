package net.unbeta.hg.bot;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.unbeta.content.bee.BeeSwarmEntity;
import net.unbeta.content.endersnail.EndersnailEntity;
import net.unbeta.content.enderpost.EnderpostEntity;
import net.unbeta.content.goldreath.GoldreathEntity;
import net.unbeta.content.haunted.StalkerEntity;
import net.unbeta.content.haunted.StalkerGrip;
import net.unbeta.content.icehold.FreezeEntity;
import net.unbeta.content.serpent.BoneSerpentEntity;
import net.unbeta.content.serpent.BoneSerpentPartEntity;
import net.unbeta.content.taser.Taser;
import net.unbeta.content.taser.TazeEntity;
import net.unbeta.content.termite.TermiteEntity;
import net.unbeta.content.unlikelike.UnlikeLikeEntity;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * What a bot knows about Unbeta, as a player knows it. A Steady, Sharp or Ace has played before: it
 * knows what each of these things does. A Rookie or Casual is new here: it has never seen any of
 * them, and finds out the way anyone does, by having it happen (or watching it happen to someone
 * else). What it learns it keeps for the rest of the round, through its deaths.
 *
 * <p>Nothing here looks anything up. A bot learns from what it would feel, or read off its own
 * screen, or from what its eyes have in view.
 */
final class Lore {

    enum Topic {
        BEES("bees"), UNLIKE("Unlike Likes"), TASER("Tasers"), TAZE("Tazes"), FREEZE("Freezes"),
        COLD("freezing water"), GOLDREATH("Goldreaths"), STALKER("Stalkers"), SERPENT("Bone Serpents"),
        SNAIL("Endersnails"), TERMITE("Termites"), ENDERPOST("Enderposts"), STRONGHOLD("strongholds and their vaults");

        final String label;

        Topic(String label) { this.label = label; }
    }

    private final Brain br;
    /** From when it knows each (a lesson takes a few seconds to sink in). */
    private final Map<Topic, Long> knownFrom = new EnumMap<>(Topic.class);
    /** Things it has already stopped and stared at, and how often for each kind. */
    private final Set<Integer> stared = new HashSet<>();
    private final Map<Topic, Integer> stares = new EnumMap<>(Topic.class);

    /** The Unlike Like that has it, or last had it, and when it was let go. */
    private UnlikeLikeEntity grabber;
    UnlikeLikeEntity thief;
    long robbedAt = -100000;
    /** How many times running it has been robbed while trying to get its things back. */
    int robbedAgain;
    long stunnedAt = -100000;

    Lore(Brain br) {
        this.br = br;
    }

    /** New to Unbeta (Rookies and Casuals)? */
    boolean novice() {
        return br.body.hands.grade.ordinal() < Hands.Grade.STEADY.ordinal();
    }

    boolean knows(Topic t) {
        if (!novice()) return true;
        Long from = knownFrom.get(t);
        return from != null && br.now() >= from;
    }

    void learn(Topic t, String how) {
        if (!novice() || knownFrom.containsKey(t)) return;
        knownFrom.put(t, br.now() + 80);
        br.record("LEARNED about " + t.label + ": " + how);
    }

    String summary() {
        if (!novice()) return "Knows Unbeta: has played it before.";
        StringJoiner j = new StringJoiner(", ");
        for (Topic t : knownFrom.keySet()) j.add(t.label);
        return knownFrom.isEmpty() ? "New to Unbeta: hasn't learned about any of its dangers yet." : "New to Unbeta: has learned about " + j + ".";
    }

    /** What this is, if it's one of Unbeta's own. */
    static Topic topic(Entity e) {
        if (e instanceof BeeSwarmEntity) return Topic.BEES;
        if (e instanceof UnlikeLikeEntity) return Topic.UNLIKE;
        if (e instanceof TazeEntity) return Topic.TAZE;
        if (e instanceof FreezeEntity) return Topic.FREEZE;
        if (e instanceof GoldreathEntity) return Topic.GOLDREATH;
        if (e instanceof StalkerEntity) return Topic.STALKER;
        if (e instanceof BoneSerpentEntity || e instanceof BoneSerpentPartEntity) return Topic.SERPENT;
        if (e instanceof EndersnailEntity) return Topic.SNAIL;
        if (e instanceof TermiteEntity) return Topic.TERMITE;
        if (e instanceof EnderpostEntity) return Topic.ENDERPOST;
        return null;
    }

    /** Something strange in view that it hasn't had a good look at yet, or null. */
    LivingEntity strange(double range) {
        if (!novice()) return null;
        for (Entity e : br.senses.visible()) {
            Topic t = topic(e);
            if (t == null || !(e instanceof LivingEntity le) || knownFrom.containsKey(t)) continue;
            if (stared.contains(e.getId()) || stares.getOrDefault(t, 0) >= 2) continue;
            if (e.squaredDistanceTo(br.bot()) <= range * range) return le;
        }
        return null;
    }

    void staredAt(Entity e) {
        stared.add(e.getId());
        Topic t = topic(e);
        if (t != null) stares.merge(t, 1, Integer::sum);
    }

    /** Held fast by something: nothing it wants to do will happen till it's let go. */
    boolean helpless() {
        return grabber != null || Taser.isStunned(br.bot());
    }

    /** Every tick: what its own body is telling it. */
    void feel() {
        PlayerEntity me = br.bot();
        long now = br.now();
        if (Taser.isStunned(me)) {
            boolean taze = br.senses.visible(TazeEntity.class).stream().anyMatch(t -> t.squaredDistanceTo(me) < 256);
            learn(taze ? Topic.TAZE : Topic.TASER, "it stunned me");
            stunnedAt = now;
        }
        if (grabber != null) {
            if (grabber.grabbedPlayer == me && !grabber.isRemoved()) return;
            learn(Topic.UNLIKE, "it swallowed me and took something");
            robbedAgain = now - robbedAt < 2400 ? robbedAgain + 1 : 0;
            thief = grabber;
            robbedAt = now;
            grabber = null;
            br.chat(br.pickLine("it took my stuff", "hey give that back", "what just ate me"));
            return;
        }
        if (me.age % 5 != 0) return;
        for (UnlikeLikeEntity u : br.world().getEntitiesByClass(UnlikeLikeEntity.class, me.getBoundingBox().expand(4), u -> u.grabbedPlayer == me)) {
            grabber = u;      // it says so over the hotbar
            return;
        }
        if (me.isTouchingWater() && me.getFrozenTicks() >= me.getMinFreezeDamageTicks()) learn(Topic.COLD, "the water froze me");
        if (StalkerGrip.held(me)) learn(Topic.STALKER, "it took hold of me");
        if (me.hurtTime > 0 && me.getAttacker() != null) {
            Topic t = topic(me.getAttacker());
            if (t != null) learn(t, "it hurt me");
        }
    }

    /** Each look: what it can see happening to other people. */
    void watch() {
        for (Entity e : br.senses.visible()) {
            if (e instanceof UnlikeLikeEntity u && u.grabbedPlayer != null && u.grabbedPlayer != br.bot()) learn(Topic.UNLIKE, "saw it swallow someone");
            if (e instanceof PlayerEntity p && Taser.isStunned(p)) learn(Topic.TASER, "saw " + p.getName().getString() + " get stunned");
            // A Stalker about, to anyone who knows what one is, means a Haunted Village.
            if (e instanceof StalkerEntity && knows(Topic.STRONGHOLD)) {
                BlockPos at = e.getBlockPos();
                if (br.notebook.nearest(Notebook.Kind.HOLD, at, 8) == null) {
                    br.notebook.note(Notebook.Kind.HOLD, at, br.now(), "Haunted Village", br.bot().getBlockPos());
                }
            }
        }
    }
}
