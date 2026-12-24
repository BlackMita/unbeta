package net.unbeta.content.train;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.unbeta.content.cart.Carts;
import net.unbeta.content.cart.UnbetaMinecartEntity;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * A test aid (operators only): /unbeta_traintest finds a rail line that crosses the edge of the face you're on,
 * sets a two-cart train (copper chain) on it heading over the edge with you riding the back cart, and logs where
 * the carts and you are, tick by tick, as it goes over.
 */
public final class TrainEdgeTest {

    private TrainEdgeTest() {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Unbeta Train Test");
    private static final List<Entity> WATCH = new ArrayList<>();
    private static int ticks;
    /** First "find": only go and stand near the gate (so the ground there loads); then start the train. */
    private static boolean find;
    private static int foundX = Integer.MIN_VALUE;

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
                CommandManager.literal("unbeta_traintest").requires(s -> s.hasPermissionLevel(2))
                        .then(CommandManager.literal("find").executes(ctx -> {
                            find = true;
                            run(ctx.getSource().getPlayerOrThrow());
                            return 1;
                        }))
                        .executes(ctx -> {
                            find = false;
                            run(ctx.getSource().getPlayerOrThrow());
                            return 1;
                        })));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (WATCH.isEmpty() || ticks-- <= 0) {
                WATCH.clear();
                return;
            }
            // A push for the first second and a half, towards the edge.
            if (ticks > 170) for (int i = 0; i < 2; i++) WATCH.get(i).setVelocity(0, WATCH.get(i).getVelocity().y, 0.45);
            StringBuilder sb = new StringBuilder("TRAIN");
            for (Entity e : WATCH) {
                CubeLayout l = Cube.of(e.getWorld());
                int face = l == null ? -1 : l.faceIndexAt(MathHelper.floor(e.getX()));
                sb.append(String.format(" | %s f%d %.2f %.2f %.2f age %d v %.2f%s", e.getType().getUntranslatedName(), face, e.getX(), e.getY(), e.getZ(), e.age, e.getVelocity().length(),
                        e.isRemoved() ? " REMOVED" : e.getVehicle() != null ? " riding" : ""));
            }
            LOG.info(sb.toString());
        });
    }

    private static void run(ServerPlayerEntity player) {
        ServerWorld world = player.getServerWorld();
        CubeLayout layout = Cube.of(world);
        if (layout == null) return;
        int face = layout.faceIndexAt(MathHelper.floor(player.getX()));
        int off = layout.offsetX(face), r = layout.radius;
        // A gate on this face's +z edge: a rail on the last column, with rail running back from it.
        int fromX = foundX != Integer.MIN_VALUE && !find ? foundX : -r + 8;
        for (int x = fromX; x < r - 8; x++) {
            int z = r - 1;
            for (int y = 160; y > world.getBottomY(); y--) {
                BlockPos p = new BlockPos(off + x, y, z);
                if (!world.getBlockState(p).isIn(BlockTags.RAILS)) continue;
                List<BlockPos> back = new ArrayList<>();
                BlockPos q = p;
                for (int k = 0; k < 12; k++) {
                    BlockPos next = null;
                    for (int dy = -1; dy <= 1 && next == null; dy++) {
                        BlockPos t = q.add(0, dy, -1);
                        if (world.getBlockState(t).isIn(BlockTags.RAILS)) next = t;
                    }
                    if (next == null) break;
                    back.add(next);
                    q = next;
                }
                if (back.size() < 10) continue;
                foundX = x;
                if (find) {
                    player.teleport(world, p.getX() + 3.5, p.getY() + 3, p.getZ() - 8.5, 0, 20);
                    LOG.info("TRAIN went to gate at {}", p);
                    return;
                }
                // No brakes on the way: powered rails here become plain rails, for the test.
                List<BlockPos> all = new ArrayList<>(back);
                all.add(p);
                for (BlockPos b : all) {
                    net.minecraft.block.BlockState st = world.getBlockState(b);
                    if (st.isOf(net.minecraft.block.Blocks.POWERED_RAIL)) {
                        world.setBlockState(b, net.minecraft.block.Blocks.RAIL.getDefaultState()
                                .with(net.minecraft.block.RailBlock.SHAPE, st.get(net.minecraft.block.PoweredRailBlock.SHAPE)), 2);
                    }
                }
                LOG.info("TRAIN gate at {} on face {}", p, face);
                UnbetaMinecartEntity lead = cart(world, back.get(3));
                UnbetaMinecartEntity rear = cart(world, back.get(5));
                ((TrainCart) lead).unbeta_setLink(1, rear.getUuid(), TrainCart.COPPER);
                ((TrainCart) rear).unbeta_setLink(0, lead.getUuid(), TrainCart.COPPER);
                player.teleport(world, rear.getX(), rear.getY() + 1, rear.getZ(), 0, 20);
                player.startRiding(rear, true);
                lead.setVelocity(0, 0, 0.45);
                rear.setVelocity(0, 0, 0.45);
                WATCH.clear();
                WATCH.add(lead);
                WATCH.add(rear);
                WATCH.add(player);
                ticks = 200;
                return;
            }
        }
        LOG.info("TRAIN no gate found");
    }

    private static UnbetaMinecartEntity cart(ServerWorld world, BlockPos rail) {
        UnbetaMinecartEntity c = new UnbetaMinecartEntity(Carts.CART, world);
        c.refreshPositionAndAngles(rail.getX() + 0.5, rail.getY() + 0.0625, rail.getZ() + 0.5, 90, 0);
        boolean added = world.spawnEntity(c);
        LOG.info("TRAIN cart added {} ticking {} at {}", added, world.shouldTickEntity(c.getBlockPos()), c.getBlockPos());
        return c;
    }
}
