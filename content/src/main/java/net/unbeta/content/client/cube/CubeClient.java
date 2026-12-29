package net.unbeta.content.client.cube;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;

import java.util.List;

/** The player's game learns the cube planet's size from the server when it joins, and forgets it when it leaves. */
public final class CubeClient {

    private CubeClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(Cube.LAYOUT_PACKET, (client, handler, buf, sender) -> {
            int chunks = buf.readVarInt();
            Cube.setClientLayout(chunks > 0 ? new CubeLayout(chunks) : null);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Cube.setClientLayout(null));
        CubeGravityClient.register();
        String planetTest = System.getProperty("unbeta.planet.test");
        if (planetTest != null) {
            // Test aid: opens Create New World and Customize Planet with this seed, screenshots it, and quits.
            long[] at = {-1};
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
                at[0]++;
                if (client.currentScreen instanceof net.minecraft.client.gui.screen.TitleScreen title && at[0] > 40 && at[0] < 1000) {
                    net.minecraft.client.gui.screen.world.CreateWorldScreen.create(client, title);
                    at[0] = 1000;
                } else if (client.currentScreen instanceof net.minecraft.client.gui.screen.world.CreateWorldScreen create && at[0] > 1040 && at[0] < 2000) {
                    create.getWorldCreator().setSeed(planetTest);
                    var provider = create.getWorldCreator().getLevelScreenProvider();
                    org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("planet test: provider {}", provider);
                    if (provider != null) client.setScreen(provider.createEditScreen(create, create.getWorldCreator().getGeneratorOptionsHolder()));
                    at[0] = 2000;
                } else if (at[0] == 2100 || at[0] == 2690 || at[0] == 2800 || at[0] == 3400 || at[0] == 3900) {
                    net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, "planet" + at[0] + ".png", client.getFramebuffer(), t -> {});
                } else if (at[0] == 2700 && client.currentScreen != null && !Boolean.getBoolean("unbeta.planet.nosearch")) {
                    // Tick Tundra (4th biome) and Villages (4th structure), then Search.
                    int w = client.currentScreen.width;
                    client.currentScreen.mouseClicked(12, 28 + 14 + 3 * 11 + 4, 0);
                    Integer cross = Integer.getInteger("unbeta.planet.cross");
                    if (cross != null) {
                        client.currentScreen.mouseClicked(12, 28 + 14 + cross * 11 + 4, 0);
                        client.currentScreen.mouseClicked(12, 28 + 14 + cross * 11 + 4, 0);
                    }
                    client.currentScreen.mouseClicked(w - 8 - 120 + 4, 28 + 14 + (System.getProperty("unbeta.planet.row") == null ? 3 : Integer.getInteger("unbeta.planet.row")) * 11 + 4, 0);
                } else if (at[0] == 2900 && client.currentScreen != null && !Boolean.getBoolean("unbeta.planet.nosearch")) {
                    for (var child : client.currentScreen.children()) {
                        if (child instanceof net.minecraft.client.gui.widget.ButtonWidget b && b.getMessage().getString().equals("Start")) b.onPress();
                    }
                } else if (at[0] == 3300 && Boolean.getBoolean("unbeta.planet.spawn") && client.currentScreen != null) {
                    // The Spawn button, once; then (after the photo) Done, and what the new world will be told.
                    for (var child : client.currentScreen.children()) {
                        if (child instanceof net.minecraft.client.gui.widget.CyclingButtonWidget<?> b && b.getMessage().getString().startsWith("Spawn")) b.onPress();
                    }
                } else if (at[0] == 3500 && Boolean.getBoolean("unbeta.planet.spawn") && client.currentScreen != null) {
                    for (var child : List.copyOf(client.currentScreen.children())) {
                        if (child instanceof net.minecraft.client.gui.widget.ButtonWidget b && b.getMessage().getString().equals("Done")) b.onPress();
                    }
                    if (client.currentScreen instanceof net.minecraft.client.gui.screen.world.CreateWorldScreen c) {
                        org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info("planet test: start face {}", c.getWorldCreator().getGameRules().getInt(Cube.START_RULE));
                    }
                } else if (at[0] == 3960) {
                    client.scheduleStop();
                }
            });
        }
        String driver = System.getProperty("unbeta.test.driver");
        if (driver != null) TestDriver.start(driver);
        String probe = System.getProperty("unbeta.cube.probe");
        if (probe != null) {
            // Test aid: the light this game has at chosen blocks ("x_y_z|x_y_z"), logged every 5 seconds.
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (client.world == null || client.world.getTime() % 100 != 0) return;
                StringBuilder sb = new StringBuilder("client light probe");
                for (String p : probe.split("\\|")) {
                    String[] c = p.trim().split("[ _]");
                    net.minecraft.util.math.BlockPos bp = new net.minecraft.util.math.BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
                    sb.append(" | ").append(p.trim()).append(" b").append(client.world.getLightLevel(net.minecraft.world.LightType.BLOCK, bp))
                            .append(" s").append(client.world.getLightLevel(net.minecraft.world.LightType.SKY, bp));
                }
                org.slf4j.LoggerFactory.getLogger("Unbeta Cube").info(sb.toString());
            });
        }
    }
}
