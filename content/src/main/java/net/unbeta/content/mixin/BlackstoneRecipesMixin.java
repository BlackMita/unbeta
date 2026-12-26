package net.unbeta.content.mixin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.recipe.RecipeManager;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.profiler.Profiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Blackstone crafts whatever cobblestone does: every crafting recipe asking for cobblestone takes either (except those
 * that make cobblestone things, or that already have a blackstone version of their own).
 */
@Mixin(value = RecipeManager.class, priority = 900)
public class BlackstoneRecipesMixin {

    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/resource/ResourceManager;Lnet/minecraft/util/profiler/Profiler;)V", at = @At("HEAD"))
    private void unbeta_blackstone(Map<Identifier, JsonElement> map, ResourceManager manager, Profiler profiler, CallbackInfo ci) {
        for (JsonElement e : map.values()) {
            if (!(e instanceof JsonObject recipe) || !recipe.has("type")) continue;
            String type = recipe.get("type").getAsString();
            if (!type.contains("crafting")) continue;
            String result = String.valueOf(recipe.get("result"));
            if (result.contains("cobblestone") || result.contains("mossy")) continue;
            if (recipe.get("key") instanceof JsonObject key) {
                for (String k : java.util.List.copyOf(key.keySet())) key.add(k, unbeta_either(key.get(k)));
            }
            if (recipe.get("ingredients") instanceof JsonArray list) {
                for (int i = 0; i < list.size(); i++) list.set(i, unbeta_either(list.get(i)));
            }
        }
    }

    /** The same ingredient; if it takes cobblestone, blackstone too. */
    @Unique
    private static JsonElement unbeta_either(JsonElement in) {
        JsonArray options = new JsonArray();
        if (in instanceof JsonArray a) options.addAll(a);
        else options.add(in);
        boolean cobble = false, black = false;
        for (JsonElement o : options) {
            if (!(o instanceof JsonObject obj) || !obj.has("item")) continue;
            String item = obj.get("item").getAsString();
            cobble |= item.equals("minecraft:cobblestone");
            black |= item.equals("minecraft:blackstone");
        }
        if (!cobble || black) return in;
        JsonObject extra = new JsonObject();
        extra.addProperty("item", "minecraft:blackstone");
        options.add(extra);
        return options;
    }
}
