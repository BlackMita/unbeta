package net.unbeta.content.client.cart;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.AbstractFurnaceScreen;
import net.minecraft.client.gui.screen.recipebook.FurnaceRecipeBookScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.unbeta.content.cart.EngineScreenHandler;

/** A minecart engine's furnace screen: the cooking and output slots greyed out. */
public class EngineScreen extends AbstractFurnaceScreen<EngineScreenHandler> {

    private static final Identifier TEXTURE = new Identifier("textures/gui/container/furnace.png");

    public EngineScreen(EngineScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, new FurnaceRecipeBookScreen(), inventory, title, TEXTURE);
    }

    @Override
    protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
        super.drawBackground(context, delta, mouseX, mouseY);
        int x = this.x, y = this.y;
        context.fill(x + 55, y + 16, x + 73, y + 34, 0xFFC6C6C6); // panel grey, as the clambox shows its unused slot
        context.fill(x + 111, y + 30, x + 136, y + 55, 0xFFC6C6C6);
    }
}
