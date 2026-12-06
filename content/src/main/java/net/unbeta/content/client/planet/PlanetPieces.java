package net.unbeta.content.client.planet;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.LifecycledResourceManagerImpl;
import net.minecraft.resource.ResourcePackManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorage;
import net.unbeta.content.mixin.CreateWorldPacksAccess;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/**
 * The structure pieces of the world about to be made (from its data packs), so Customize Planet can lay structures
 * out exactly as the world will and count only those that really fit. Closed with the screen.
 */
final class PlanetPieces implements AutoCloseable {

    final StructureTemplateManager templates;
    private final LifecycledResourceManagerImpl resources;
    private final LevelStorage.Session session;
    private final Path dir;

    private PlanetPieces(StructureTemplateManager templates, LifecycledResourceManagerImpl resources, LevelStorage.Session session, Path dir) {
        this.templates = templates;
        this.resources = resources;
        this.session = session;
        this.dir = dir;
    }

    static @Nullable PlanetPieces open(CreateWorldScreen screen, DynamicRegistryManager registries) {
        try {
            ResourcePackManager packs = ((CreateWorldPacksAccess) screen).unbeta$packManager();
            if (packs == null) {
                // Not made yet (it is made when the player opens the data pack list): the packs the new world
                // starts with, as Create New World itself chooses them.
                packs = new ResourcePackManager(new net.minecraft.resource.VanillaDataPackProvider());
                packs.scanPacks();
                packs.setEnabledProfiles(screen.getWorldCreator().getGeneratorOptionsHolder().dataConfiguration().dataPacks().getEnabled());
            }
            LifecycledResourceManagerImpl resources = new LifecycledResourceManagerImpl(ResourceType.SERVER_DATA, packs.createResourcePacks());
            // The game keeps structures saved with a structure block in the world's folder; a throwaway one here.
            Path dir = Files.createTempDirectory("unbeta-planet");
            LevelStorage.Session session = LevelStorage.create(dir).createSessionWithoutSymlinkCheck("preview");
            StructureTemplateManager templates = new StructureTemplateManager(resources, session,
                    MinecraftClient.getInstance().getDataFixer(), registries.getWrapperOrThrow(RegistryKeys.BLOCK));
            return new PlanetPieces(templates, resources, session, dir);
        } catch (Throwable t) {
            org.slf4j.LoggerFactory.getLogger("Unbeta Cube").warn("Planet preview: no structure pieces ({}); structure counts are estimates", t.toString());
            return null;
        }
    }

    @Override
    public void close() {
        try {
            this.resources.close();
        } catch (Throwable ignored) {
        }
        try {
            this.session.close();
        } catch (Throwable ignored) {
        }
        try (var walk = Files.walk(this.dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (Throwable ignored) {
        }
    }
}
