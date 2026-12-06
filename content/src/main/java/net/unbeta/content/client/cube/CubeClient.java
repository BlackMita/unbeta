package net.unbeta.content.client.cube;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.unbeta.content.cube.Cube;
import net.unbeta.content.cube.CubeLayout;

/** The player's game learns the cube planet's size from the server when it joins, and forgets it when it leaves. */
public final class CubeClient {

    private CubeClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(Cube.LAYOUT_PACKET, (client, handler, buf, sender) -> {
            int chunks = buf.readVarInt();
            Cube.setClientLayout(chunks > 0 ? new CubeLayout(chunks) : null);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Cube.setClientLayout(null));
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
