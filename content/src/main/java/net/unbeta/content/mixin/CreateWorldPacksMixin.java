package net.unbeta.content.mixin;

import com.mojang.datafixers.util.Pair;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.widget.TabNavigationWidget;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.resource.ResourcePackManager;
import net.unbeta.content.UnbetaContent;
import net.unbeta.content.client.island.ContinentsOption;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Lets the Continents switch turn its datapack on and off as the Data Packs screen does, and come back to the World tab. */
@Mixin(CreateWorldScreen.class)
public abstract class CreateWorldPacksMixin implements ContinentsOption.Packs {

    @Shadow @Nullable private TabNavigationWidget tabNavigation;
    @Unique private boolean unbeta_toWorldTab;

    @Shadow @Nullable private Pair<Path, ResourcePackManager> getScannedPack(DataConfiguration dataConfiguration) {
        throw new AssertionError();
    }

    @Shadow private void applyDataPacks(ResourcePackManager dataPackManager, boolean fromPackScreen, Consumer<DataConfiguration> configurationSetter) {
        throw new AssertionError();
    }

    @Override
    public void unbeta$setPack(String file, boolean on) {
        CreateWorldScreen self = (CreateWorldScreen) (Object) this;
        Pair<Path, ResourcePackManager> scanned = this.getScannedPack(self.getWorldCreator().getGeneratorOptionsHolder().dataConfiguration());
        if (scanned == null) return;
        ResourcePackManager packs = scanned.getSecond();
        List<String> enabled = new ArrayList<>(packs.getEnabledNames());
        enabled.remove("file/" + file);
        // The new world's datapacks wait in this folder: whatever is in it goes into the world.
        Path at = scanned.getFirst().resolve(file);
        try {
            if (on) {
                try (InputStream in = UnbetaContent.class.getResourceAsStream("/unbeta_bundled_datapacks/" + file)) {
                    if (in == null) return;
                    Files.copy(in, at, StandardCopyOption.REPLACE_EXISTING);
                }
                enabled.add("file/" + file);      // last: over the game's own
            } else {
                Files.deleteIfExists(at);
            }
        } catch (IOException e) {
            UnbetaContent.LOG.error("[Unbeta] Couldn't switch the datapack {}", file, e);
            if (on) return;
        }
        packs.scanPacks();
        packs.setEnabledProfiles(enabled);
        this.unbeta_toWorldTab = true;
        this.applyDataPacks(packs, false, was -> net.minecraft.client.MinecraftClient.getInstance().setScreen(self));
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void unbeta_backToWorldTab(CallbackInfo ci) {
        if (!this.unbeta_toWorldTab || this.tabNavigation == null) return;
        this.unbeta_toWorldTab = false;
        this.tabNavigation.selectTab(1, false);
    }
}
