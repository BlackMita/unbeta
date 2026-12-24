package net.unbeta.content.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Home switches between Survival and Creative, where cheats are on (you may use /gamemode). Rebindable in Controls.
 */
public final class GameModeKey {

    private GameModeKey() {}

    public static void register() {
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.unbeta-content.toggle_gamemode", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_HOME, "key.categories.misc"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) {
                if (client.player == null || client.interactionManager == null) return;
                if (!client.player.hasPermissionLevel(2)) {
                    client.player.sendMessage(net.minecraft.text.Text.literal("Cheats are off: no switching game mode.")
                            .formatted(net.minecraft.util.Formatting.GRAY), true);
                    return;
                }
                boolean creative = client.interactionManager.getCurrentGameMode() == net.minecraft.world.GameMode.CREATIVE;
                client.player.networkHandler.sendChatCommand(creative ? "gamemode survival" : "gamemode creative");
            }
        });
    }
}
