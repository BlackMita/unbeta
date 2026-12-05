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
    }
}
