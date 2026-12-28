package net.unbeta.content.stronghold;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;

/**
 * /unbeta stronghold - says whether you're inside the stronghold, and which piece.
 * A way to see the metric directly before anything is built on top of it.
 */
public final class StrongholdDebugCommand {

    private StrongholdDebugCommand() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> build(dispatcher));
    }

    private static void build(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("unbeta")
                .then(CommandManager.literal("stronghold").executes(ctx -> {
                    ServerCommandSource src = ctx.getSource();
                    BlockPos pos = BlockPos.ofFloored(src.getPosition());
                    StructureStart start = StrongholdSpace.startAt(src.getWorld(), pos);
                    StructurePiece piece = StrongholdSpace.pieceAt(src.getWorld(), pos);

                    if (piece != null) {
                        BlockBox b = piece.getBoundingBox();
                        src.sendFeedback(() -> Text.literal("INSIDE the stronghold")
                                .formatted(Formatting.GREEN)
                                .append(Text.literal(" - piece " + piece.getType()
                                        + " [" + b.getMinX() + "," + b.getMinY() + "," + b.getMinZ()
                                        + " to " + b.getMaxX() + "," + b.getMaxY() + "," + b.getMaxZ() + "]")
                                        .formatted(Formatting.GRAY)), false);
                    } else if (start != null) {
                        // Only reachable in the margin: vanilla's own check said no, ours said yes.
                        src.sendFeedback(() -> Text.literal("Just outside a piece (within the doorway margin)")
                                .formatted(Formatting.YELLOW), false);
                    } else {
                        src.sendFeedback(() -> Text.literal("Not in a stronghold")
                                .formatted(Formatting.RED), false);
                    }
                    return 1;
                }))
                .then(CommandManager.literal("goto").requires(src -> src.hasPermissionLevel(2))
                        .then(go("stronghold")).then(go("burnhold")).then(go("darkhold")).then(go("skyhold")).then(go("icehold")).then(go("haunted_village")))
                .then(CommandManager.literal("station").requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> station(ctx.getSource(), 0, false))
                        .then(CommandManager.literal("next").executes(ctx -> station(ctx.getSource(), 1, false)))
                        .then(CommandManager.literal("deep").executes(ctx -> station(ctx.getSource(), 0, true))))
                .then(CommandManager.literal("burnhold").requires(src -> src.hasPermissionLevel(2)).executes(ctx -> go(ctx.getSource(), "burnhold"))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<ServerCommandSource> go(String kind) {
        return CommandManager.literal(kind).executes(ctx -> go(ctx.getSource(), kind));
    }

    /** Takes you over the nearest stronghold of one kind. */
    private static int go(ServerCommandSource src, String kind) {
        var world = src.getWorld();
        var at = BlockPos.ofFloored(src.getPosition());
        var p = net.unbeta.content.cube.HoldPlan.nearest(world, java.util.List.of(net.unbeta.content.cube.CubeHolds.Kind.byId(kind)), at.getX(), at.getZ(), 200);
        if (p == null) {
            src.sendFeedback(() -> Text.literal("No " + kind + " found"), false);
            return 0;
        }
        BlockPos found = p.pos().getStartPos();
        if (src.getEntity() != null) src.getEntity().teleport(found.getX() + 8.5, kind.equals("icehold") ? 255 : kind.equals("skyhold") ? 300 : 200, found.getZ() + 8.5);
        src.sendFeedback(() -> net.unbeta.content.cube.CubeCoords.line("Nearest " + kind + " is at ", world, found), false);
        return 1;
    }

    /** Takes you over the nearest train station (skip: past that many; deep: an underground one). */
    private static int station(ServerCommandSource src, int skip, boolean deep) {
        var world = src.getWorld();
        var at = BlockPos.ofFloored(src.getPosition());
        java.util.List<net.unbeta.content.rails.RailPlan.Node> found = new java.util.ArrayList<>();
        java.util.List<net.unbeta.content.rails.RailPlan.Net> all = new java.util.ArrayList<>();
        if (net.unbeta.content.cube.Cube.of(world) == null) all.addAll(java.util.List.of(net.unbeta.content.rails.RailSegmentFeature.nets(world, world, 0)));
        else for (int f = 0; f < 6; f++) all.addAll(java.util.List.of(net.unbeta.content.rails.RailSegmentFeature.nets(world, world, f)));
        for (var rails : all) {
            if (rails.deep != deep) continue;
            boolean cube = net.unbeta.content.cube.Cube.of(world) != null;
            int cx = cube ? 0 : net.unbeta.content.rails.RailNetwork.cellOf(at.getX() - rails.off), cz = cube ? 0 : net.unbeta.content.rails.RailNetwork.cellOf(at.getZ());
            for (int i = -6; i <= 6; i++) for (int j = -6; j <= 6; j++) {
                var n = net.unbeta.content.rails.RailPlan.node(rails, cx + i, cz + j);
                if (n != null && n.station) found.add(n);
            }
        }
        found.sort(java.util.Comparator.comparingDouble(n -> Math.hypot(n.x - at.getX(), n.z - at.getZ())));
        if (found.size() <= skip) {
            src.sendFeedback(() -> Text.literal("No station found"), false);
            return 0;
        }
        var n = found.get(skip);
        if (src.getEntity() != null) src.getEntity().teleport(n.x + 0.5, n.y + (deep ? 1 : 40), n.z + 0.5);
        src.sendFeedback(() -> net.unbeta.content.cube.CubeCoords.line((deep ? "Underground station" : "Station") + " at ", world, new BlockPos(n.x, n.y, n.z)), false);
        return 1;
    }
}
