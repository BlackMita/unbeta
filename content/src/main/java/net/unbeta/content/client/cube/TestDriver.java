package net.unbeta.content.client.cube;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Test aid (-Dunbeta.test.driver=file): plays a script once the player is in a world. Lines: "wait N" (ticks),
 * "cmd TEXT" (a command, without the slash), "chat TEXT", "shot NAME" (a screenshot), "hud on|off", "key forward|back|
 * left|right|jump|sneak N" (holds a movement key for N ticks), "look YAW PITCH", "state" (logs where the player is), "trace N" (logs it each tick
 * for N ticks), "quit". Nothing runs without the property.
 */
final class TestDriver {

    private TestDriver() {}

    private static final List<String> LINES = new ArrayList<>();
    private static int line, waiting;
    private static String held;
    private static int heldTicks;
    private static int tracing;

    static void start(String file) {
        try {
            LINES.addAll(Files.readAllLines(Path.of(file)));
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger("Unbeta Test").warn("No driver script: {}", e.toString());
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(TestDriver::tick);
    }

    private static net.minecraft.client.option.KeyBinding key(MinecraftClient c, String name) {
        return switch (name) {
            case "forward" -> c.options.forwardKey;
            case "back" -> c.options.backKey;
            case "left" -> c.options.leftKey;
            case "right" -> c.options.rightKey;
            case "jump" -> c.options.jumpKey;
            case "sneak" -> c.options.sneakKey;
            case "attack" -> c.options.attackKey;
            case "use" -> c.options.useKey;
            default -> null;
        };
    }

    /** Logs where the player is: place, face, gravity, look, motion, the cube direction it carries. */
    private static void state(MinecraftClient c) {
        var p = c.player;
        var layout = net.unbeta.content.cube.Cube.of(c.world);
        int face = layout == null ? -1 : layout.faceIndexAt(net.minecraft.util.math.MathHelper.floor(p.getX()));
        org.slf4j.LoggerFactory.getLogger("Unbeta Test").info(String.format(
                "state t%d pos %.2f %.2f %.2f face %d grav %s locked %s core %s yaw %.1f pitch %.1f vel %.3f %.3f %.3f ground %s",
                c.world.getTime(), p.getX(), p.getY(), p.getZ(), face,
                gravity_changer.api.GravityChangerAPI.getGravityDirection(p),
                net.unbeta.content.gravity.CubeGravity.locked(p), net.unbeta.content.gravity.HeavyCore.heldDown(p),
                p.getYaw(), p.getPitch(), p.getVelocity().x, p.getVelocity().y, p.getVelocity().z, p.isOnGround()));
    }

    private static void tick(MinecraftClient c) {
        if (c.player == null || c.world == null) return;
        if (held != null) {
            // Several keys at once: "sneak+forward".
            boolean down = heldTicks-- > 0;
            for (String name : held.split("\\+")) {
                var k = key(c, name);
                if (k != null) k.setPressed(down);
            }
            if (!down) held = null;
        }
        if (tracing > 0) {
            tracing--;
            state(c);
        }
        if (waiting > 0) {
            waiting--;
            return;
        }
        while (line < LINES.size()) {
            String l = LINES.get(line++).trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            org.slf4j.LoggerFactory.getLogger("Unbeta Test").info("driver: {}", l);
            String[] p = l.split(" ", 2);
            String arg = p.length > 1 ? p[1] : "";
            switch (p[0]) {
                case "wait" -> {
                    waiting = Integer.parseInt(arg.trim());
                    return;
                }
                case "cmd" -> c.player.networkHandler.sendChatCommand(arg);
                case "chat" -> c.player.networkHandler.sendChatMessage(arg);
                case "shot" -> ScreenshotRecorder.saveScreenshot(c.runDirectory, arg + ".png", c.getFramebuffer(), t -> {});
                case "hud" -> c.options.hudHidden = arg.equals("off");
                case "key" -> {
                    String[] a = arg.split(" ");
                    held = a[0];
                    heldTicks = Integer.parseInt(a[1]);
                }
                case "look" -> {
                    String[] a = arg.split(" ");
                    c.player.setYaw(Float.parseFloat(a[0]));
                    c.player.setPitch(Float.parseFloat(a[1]));
                }
                case "state" -> state(c);
                case "close" -> { if (c.currentScreen != null) c.player.closeHandledScreen(); }
                case "screen" -> org.slf4j.LoggerFactory.getLogger("unbeta-test").info("SCREEN {}", c.currentScreen == null ? "none" : c.currentScreen.getClass().getSimpleName());
                case "alt" -> {   // the shape menu's key, down (1) or up (0): it reads the keyboard itself
                    try {
                        Class.forName("dev.tazer.clutternomore.client.ClutterNoMoreClient").getMethod("onKeyInput", int.class, int.class)
                                .invoke(null, 342, Integer.parseInt(arg.trim()));
                    } catch (ReflectiveOperationException e) {
                        org.slf4j.LoggerFactory.getLogger("unbeta-test").error("alt", e);
                    }
                }
                case "mine" -> mine(c, arg.trim());
                case "view" -> c.options.setPerspective(net.minecraft.client.option.Perspective.values()[Integer.parseInt(arg.trim())]);
                case "tabs" -> tabs(c);
                case "trace" -> tracing = Integer.parseInt(arg.trim());
                case "quit" -> {
                    c.scheduleStop();
                    return;
                }
                default -> org.slf4j.LoggerFactory.getLogger("Unbeta Test").warn("driver: unknown line {}", l);
            }
        }
    }

    /** Logs every creative tab and the ids of the items in it. */
    private static void tabs(net.minecraft.client.MinecraftClient c) {
        if (c.player == null) return;
        net.minecraft.item.ItemGroups.updateDisplayContext(c.player.networkHandler.getEnabledFeatures(), true, c.world.getRegistryManager());
        for (net.minecraft.item.ItemGroup g : net.minecraft.registry.Registries.ITEM_GROUP) {
            StringBuilder sb = new StringBuilder("driver: tab ").append(g.getDisplayName().getString()).append(':');
            for (net.minecraft.item.ItemStack st : g.getDisplayStacks()) sb.append(' ').append(net.minecraft.registry.Registries.ITEM.getId(st.getItem()));
            org.slf4j.LoggerFactory.getLogger("Unbeta Test").info(sb.toString());
        }
    }

    /** Seconds to mine each of these blocks (names, spaces between) with each tool, as the game reckons it now. */
    private static void mine(MinecraftClient c, String blocks) {
        var inv = c.player.getInventory();
        var was = inv.getMainHandStack();
        for (String b : blocks.split(" +")) {
            var state = net.minecraft.registry.Registries.BLOCK.get(new net.minecraft.util.Identifier(b)).getDefaultState();
            StringBuilder out = new StringBuilder("MINE " + b + ":");
            for (String t : "air wooden_pickaxe stone_pickaxe iron_pickaxe golden_pickaxe diamond_pickaxe wooden_axe stone_axe iron_axe golden_axe diamond_axe".split(" ")) {
                inv.setStack(inv.selectedSlot, new net.minecraft.item.ItemStack(net.minecraft.registry.Registries.ITEM.get(new net.minecraft.util.Identifier(t))));
                float d = state.calcBlockBreakingDelta(c.player, c.world, c.player.getBlockPos());
                out.append(String.format(" %s %.2f%s", t, Math.ceil(1 / d) / 20, c.player.canHarvest(state) ? "" : "x"));
            }
            System.out.println(out);
        }
        inv.setStack(inv.selectedSlot, was);
    }
}
