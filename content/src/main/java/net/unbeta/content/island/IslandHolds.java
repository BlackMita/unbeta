package net.unbeta.content.island;

import net.minecraft.util.math.ChunkPos;
import net.unbeta.content.cube.CubeHolds;
import net.unbeta.content.cube.CubeHolds.Kind;
import net.unbeta.content.cube.HoldPlan;
import net.unbeta.content.cube.HoldPlan.Place;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Where an island's strongholds stand. The measure is the one used everywhere, an eight-minute walk from one to the next
 * ({@link HoldPlan#WALK}): an island has one for each walk across it, squared. An island too small for that to come to
 * three still has three: one underground, one on the land and one in the sky, which of each pair being down to chance,
 * as far from each other as the island lets them be. The kinds it has no room for stay out.
 *
 * <p>Every spot is tried before it is settled on (by laying the stronghold out there), so whatever is in the plan is
 * built, and anything that looks strongholds up in the plan (/locate, Eyes of Ender, Goldreaths) tells the truth.
 */
public final class IslandHolds {

    private IslandHolds() {}

    private static final Kind[] UNDER = {Kind.STRONGHOLD, Kind.BURNHOLD}, LAND = {Kind.DARKHOLD, Kind.HAUNTED}, SKY = {Kind.SKYHOLD, Kind.ICEHOLD};
    /** Spots tried for a kind at each spacing, and the spacings it settles for in turn (as a share of the one wanted). */
    private static final int TRIES = 24;
    private static final double[] SETTLE = {1.0, 0.8, 0.6, 0.45};
    /** A volcano on an island narrower than this would be most of the island. */
    private static final double VOLCANO_ROOM = 256;

    private record Plan(long seed, int chunks, List<Place> places) {}

    private static volatile @Nullable Plan plan;

    public static void clear() {
        plan = null;
    }

    /** How many strongholds an island has. */
    public static int count(double radius) {
        double across = radius * 2 / HoldPlan.WALK;
        return Math.max(3, (int) Math.round(across * across));
    }

    /** How far from the middle of an island strongholds keep: 300 blocks, as in any world, or less on a small one. */
    public static double offMiddle(double radius) {
        return Math.min(300, radius * 0.35);
    }

    /** How far apart they'd like to be: a walk or nearly, or what the island has room for. */
    private static double apart(double radius, int count) {
        return Math.min(HoldPlan.WALK * 0.8, radius * 2.0 / Math.sqrt(count));
    }

    /** Every stronghold of the island. With no way to try a spot yet (tester null), none, and nothing is settled. */
    public static List<Place> all(long seed, int chunks, CubeHolds.@Nullable Tester tester) {
        Plan p = plan;
        if (p != null && p.seed == seed && p.chunks == chunks) return p.places;
        if (tester == null) return List.of();
        synchronized (IslandHolds.class) {
            p = plan;
            if (p != null && p.seed == seed && p.chunks == chunks) return p.places;
            List<Place> places = List.copyOf(make(seed, chunks * 8.0, tester));
            plan = new Plan(seed, chunks, places);
            StringBuilder said = new StringBuilder();
            for (Place q : places) said.append(said.isEmpty() ? "" : ", ").append(q.kind().id).append(" at ").append(q.pos().getCenterX()).append(' ').append(q.pos().getCenterZ());
            org.slf4j.LoggerFactory.getLogger("Unbeta Holds").info("Island of {} chunks: {}", chunks, places.isEmpty() ? "no strongholds fit" : said);
            return places;
        }
    }

    private static List<Place> make(long seed, double radius, CubeHolds.Tester tester) {
        Random random = new Random(seed * 6364136223846793005L ^ 0x1D1A4D5EEDL);
        int count = count(radius);
        double apart = apart(radius, count);
        List<Place> out = new ArrayList<>();
        // The land's first: it's the hardest to please, so it gets the pick of the island.
        List<List<Kind>> layers = new ArrayList<>();
        for (Kind[] pair : new Kind[][] {LAND, UNDER, SKY}) {
            List<Kind> kinds = new ArrayList<>(Arrays.asList(pair));
            if (radius < VOLCANO_ROOM) kinds.remove(Kind.BURNHOLD);
            Collections.shuffle(kinds, random);
            layers.add(kinds);
        }
        List<Integer> extra = new ArrayList<>(List.of(0, 1, 2));
        Collections.shuffle(extra, random);
        for (int i = 0; i < count; i++) {
            // One of each layer; then, on a big island, more, layer by layer, the other kind of each pair in turn.
            List<Kind> kinds = layers.get(i < 3 ? i : extra.get(i % 3));
            int turn = i / 3;
            for (int k = 0; k < kinds.size(); k++) {
                Place p = stand(kinds.get((turn + k) % kinds.size()), radius, apart, random, out, tester);
                if (p == null) continue;
                out.add(p);
                break;
            }
        }
        return out;
    }

    /** Blocks from the shore this kind's middle keeps, for all of it to be on the island (or over it). */
    private static double margin(Kind kind) {
        return switch (kind) {
            case STRONGHOLD, BURNHOLD -> 130;
            case HAUNTED -> 105;
            case DARKHOLD -> 72;
            default -> 100;
        };
    }

    private static @Nullable Place stand(Kind kind, double radius, double apart, Random random, List<Place> others, CubeHolds.Tester tester) {
        double least = offMiddle(radius);
        if (kind == Kind.BURNHOLD) least = Math.max(least, 200);      // no volcano over the middle
        double most = Math.max(least + 16, radius - margin(kind));
        for (double settle : SETTLE) {
            int tried = 0;
            for (int t = 0; t < 400 && tried < TRIES; t++) {
                double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(least * least + random.nextDouble() * (most * most - least * least));
                ChunkPos p = new ChunkPos((int) Math.floor(Math.cos(a) * r) >> 4, (int) Math.floor(Math.sin(a) * r) >> 4);
                int x = p.getCenterX(), z = p.getCenterZ();
                if (Math.hypot(x, z) < least || Island.oceanAmount(x, z) > 0.25) continue;
                double want = apart * settle;
                if (others.stream().anyMatch(o -> Math.hypot(o.pos().getCenterX() - x, o.pos().getCenterZ() - z) < want)) continue;
                tried++;
                if (tester.builds(kind, p)) return new Place(kind, p);
            }
        }
        return null;
    }
}
