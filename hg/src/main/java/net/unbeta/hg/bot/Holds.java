package net.unbeta.hg.bot;

import net.minecraft.util.math.BlockPos;
import net.unbeta.content.lockey.LockeyItem;


import static net.unbeta.hg.bot.Reaction.Outcome.DONE;
import static net.unbeta.hg.bot.Reaction.Outcome.RUNNING;

/**
 * Strongholds. Those who know Unbeta know what the signs mean: stone bricks under the ground, a wall
 * of obsidian above it, a Stalker in a doorway. Somewhere in there is a Burnt Chest with a legendary
 * in it, locked, and its key is in one of the other chests. Whether it's worth the risk is down to
 * the bot.
 */
final class Holds {

    private Holds() {}

    /** Is this mark really a sign of one? A lone block of obsidian is only where lava met water. */
    static boolean sign(Brain br, Notebook.Mark m) {
        if (m.what.contains("Stone Bricks")) return br.notebook.nearest(Notebook.Kind.RAIL, m.pos, 24) == null;
        if (!m.what.contains("bsidian")) return true;
        int near = 0;
        for (Notebook.Mark o : br.notebook.all(Notebook.Kind.HOLD)) if (o.pos.getSquaredDistance(m.pos) < 24 * 24) near++;
        return near >= 4;
    }

    static boolean hasKey(Brain br) {
        return br.body.has(LockeyItem::isLockey);
    }

    /** Where its key says its chest is (anyone holding one can ask it), or the locked chest it has seen. */
    static BlockPos vault(Brain br) {
        int slot = br.body.slot(s -> LockeyItem.isLockey(s) && LockeyItem.isBound(s));
        if (slot < 0) return null;
        BlockPos says = LockeyItem.getBoundChest(br.bot().getInventory().getStack(slot));
        return says != null ? says : br.notebook.vault;
    }

    static final class Seek extends Reaction {
        Seek() { super("K1", "Search a stronghold", Tier.NEED, 150, false, Tag.LOOTING); }
        public Reaction fresh() { return new Seek(); }

        private Notebook.Mark to;
        private Opportunity.Chest chest;
        private int scan;

        public boolean trigger(Brain br) {
            if (!br.lore.knows(Lore.Topic.STRONGHOLD)) return false;
            if (!br.body.has(Moves::weapon) || br.bot().getHealth() < 12) return false;
            if (!br.boldEnoughForHolds()) return false;
            BlockPos vault = vault(br);
            if (vault != null && near(br, vault, 120) && br.spurned.getOrDefault(vault, 0L) < br.now()) {
                because = "I have a key, and it says where its chest is";
                return true;
            }
            if (keyChest(br) != null) {
                because = "the locked chest said where its key is";
                return true;
            }
            to = next(br, 80);
            if (to == null) return false;
            because = "that's a stronghold (" + to.what + "): there's a vault in there";
            return true;
        }

        /** The chest its key is in, if the locked one has told it. */
        private static Notebook.Mark keyChest(Brain br) {
            return br.notebook.nearest(Notebook.Kind.CHEST, br.bot().getBlockPos(), 120, m -> m.what.contains("key")
                    && !br.notebook.opened.contains(m.pos) && br.spurned.getOrDefault(m.pos, 0L) < br.now());
        }

        private static boolean near(Brain br, BlockPos p, int r) {
            return p.getSquaredDistance(br.bot().getBlockPos()) < r * r;
        }

        /** The nearest sign in a part of it that it hasn't looked over yet. */
        private static Notebook.Mark next(Brain br, int range) {
            if (br.notebook.searched.size() > 40) return null;     // enough: it has the measure of the place
            return br.notebook.nearest(Notebook.Kind.HOLD, br.bot().getBlockPos(), range, m -> {
                for (BlockPos p : br.notebook.searched) if (p.getSquaredDistance(m.pos) < 49) return false;
                Long spurn = br.spurned.get(m.pos);
                if (spurn != null && spurn > br.now()) return false;
                return br.notebook.nearest(Notebook.Kind.DEATH, m.pos, 10) == null && sign(br, m);
            });
        }

        public Outcome tick(Brain br) {
            Body b = br.body;
            if (chest != null) {
                if (chest.tick(br) == RUNNING) return RUNNING;
                chest.stopped(br);
                chest = null;
                return RUNNING;
            }
            // A key in its pocket and the vault seen: straight there.
            BlockPos vault = vault(br);
            if (vault != null && br.spurned.getOrDefault(vault, 0L) < br.now()) {
                br.spurn(vault);             // one try: if it can't get there, not again for a while
                br.notebook.opened.remove(vault);
                chest = Opportunity.Chest.at(br, vault);
                if (chest != null) return RUNNING;
            }
            Notebook.Mark key = keyChest(br);
            if (key != null) {
                br.spurn(key.pos);           // (one try)
                chest = Opportunity.Chest.at(br, key.pos);
                if (chest != null) return RUNNING;
            }
            if (scan > 0) {
                scan--;
                b.stopMoving();
                b.lookAround();
                return RUNNING;
            }
            Opportunity.Chest c = new Opportunity.Chest();
            if (c.find(br, 20)) {
                chest = c;
                return RUNNING;
            }
            if (to == null) to = next(br, 48);
            if (to == null) return DONE;
            Body.Walk w = b.walkTo(to.pos, 3.0);
            if (w == Body.Walk.WALKING) return RUNNING;
            if (w == Body.Walk.FAILED) br.spurn(to.pos);
            else br.notebook.searched.add(to.pos);
            to = null;
            scan = 25 + br.random.nextInt(25);
            return RUNNING;
        }

        public void stopped(Brain br) {
            if (chest != null) chest.stopped(br);
        }
    }
}
