package net.unbeta.content.client.planet;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;

/** The colour each biome has on the planet preview: like a map, so land and sea read at a glance. */
final class PlanetColors {

    private PlanetColors() {}

    static int of(RegistryEntry<Biome> biome) {
        String path = biome.getKey().map(k -> k.getValue().getPath()).orElse("");
        if (path.contains("frozen_ocean")) return 0x8FB4D8;
        if (path.contains("cold_ocean")) return 0x2E5FA8;
        if (path.contains("lukewarm_ocean")) return 0x2A8CC4;
        if (path.contains("warm_ocean")) return 0x22A6C8;
        if (path.contains("deep")) return 0x1C3D8C;
        if (path.contains("ocean")) return 0x2B5CC0;
        if (path.contains("ice_desert")) return 0xE8F2F8;
        if (path.contains("tundra")) return 0xC9DDE3;
        if (path.contains("taiga")) return 0x4F7A62;
        if (path.contains("rainforest")) return 0x2E9E2A;
        if (path.contains("seasonal")) return 0x5A9C34;
        if (path.contains("forest")) return 0x3D7F2B;
        if (path.contains("swamp")) return 0x4C6B3A;
        if (path.contains("savanna")) return 0xB9B25A;
        if (path.contains("shrub")) return 0x8EA94A;
        if (path.contains("desert")) return 0xE3D59C;
        if (path.contains("plains")) return 0x8DC05A;
        if (path.contains("hills") || path.contains("mountain")) return 0x8A8A7A;
        if (path.contains("sky")) return 0xB8D8F0;
        // Anything else: a steady colour from its name.
        int h = path.hashCode();
        return 0x404040 | (h & 0x7F7F7F);
    }
}
