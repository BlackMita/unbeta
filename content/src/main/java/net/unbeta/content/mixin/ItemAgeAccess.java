package net.unbeta.content.mixin;

import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A dropped item's age (it despawns at 6000): a placed Magnet holds it still. */
@Mixin(ItemEntity.class)
public interface ItemAgeAccess {
    @Accessor("itemAge")
    int unbeta$age();

    @Accessor("itemAge")
    void unbeta$setAge(int age);
}
