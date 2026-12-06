package net.unbeta.content.mixin;

import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.resource.ResourcePackManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Customize Planet reads structure pieces from the data packs the new world will have. */
@Mixin(CreateWorldScreen.class)
public interface CreateWorldPacksAccess {
    @Accessor("packManager")
    ResourcePackManager unbeta$packManager();
}
