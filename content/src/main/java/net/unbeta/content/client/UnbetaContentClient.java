package net.unbeta.content.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.render.RenderLayer;
import net.unbeta.content.UnbetaContent;

/**
 * Client setup for Phase 2 content. Assigns the obsidian fire block a cutout render
 * layer so its texture draws with transparency like vanilla fire, rather than as an
 * opaque cube.
 */
public final class UnbetaContentClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        net.unbeta.content.client.cube.CubeClient.register();
        net.unbeta.content.client.GameModeKey.register();
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(net.unbeta.content.bee.BeeSwarms.SWARM,
                net.unbeta.content.client.bee.BeeSwarmRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(net.unbeta.content.spider.Spiders.SPIT,
                net.minecraft.client.render.entity.FlyingItemEntityRenderer::new);
        net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlock(net.unbeta.content.spider.Spiders.SPIT_WEB,
                net.minecraft.client.render.RenderLayer.getCutout());
        net.unbeta.content.client.critter.CritterRenderers.register();
        net.unbeta.content.client.burnhold.HeatHaze.register();
        net.unbeta.content.client.specs.EnderspecsView.register();
        net.unbeta.content.client.haunted.HauntedSky.register();
        net.unbeta.content.client.icehold.IceholdClient.register();
        net.unbeta.content.client.taser.TaserClient.register();
        net.unbeta.content.client.serpent.BoneSerpentRenderers.register();
        net.minecraft.client.gui.screen.ingame.HandledScreens.register(net.unbeta.content.cart.Carts.ENGINE_SCREEN, net.unbeta.content.client.cart.EngineScreen::new);
        net.unbeta.content.client.cube.CubeLoadProbeClient.register();
        net.unbeta.content.client.cube.CubeClientCrossing.register();
        net.unbeta.content.client.TooltipTrims.register();
        net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry.registerModelLayer(
                net.unbeta.content.client.goldreath.GoldreathModel.LAYER,
                net.unbeta.content.client.goldreath.GoldreathModel::getTexturedModelData);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                net.unbeta.content.goldreath.GoldreathRegistry.GOLDREATH,
                net.unbeta.content.client.goldreath.GoldreathRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                net.unbeta.content.goldreath.GoldreathRegistry.BULLET,
                net.unbeta.content.client.goldreath.GoldreathBulletRenderer::new);
        net.unbeta.content.client.skyhold.SkyholdFogClient.register();
        net.unbeta.content.client.glow.GlowClient.register();
        net.unbeta.content.client.train.ChainRenderer.register();
        // How worn each diamond block is, so mining cracks match the server.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(net.unbeta.content.metal.DiamondRepair.SYNC, (client, handler, buf, sender) -> {
            long pos = buf.readBlockPos().asLong();
            int uses = buf.readVarInt();
            client.execute(() -> net.unbeta.content.metal.DiamondRepair.CLIENT.put(pos, uses));
        });
        for (net.minecraft.block.Block b : net.unbeta.content.dye.DyedBlocks.CUTOUT)
            BlockRenderLayerMap.INSTANCE.putBlock(b, RenderLayer.getCutout());
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                net.unbeta.content.enderpost.EnderpostRegistry.ENDERPOST,
                net.unbeta.content.client.enderpost.EnderpostRenderer::new);
        net.unbeta.content.client.lockey.LockeyDoorsClient.register();
        net.unbeta.content.client.ladder.BurntLadderModel.register();
        net.unbeta.content.client.eating.EatingGuard.register();
        net.unbeta.content.client.burntchest.BurntChestsClient.register();
        net.unbeta.content.bucket.BucketBurn.clientClock = () -> {
            net.minecraft.client.world.ClientWorld w = net.minecraft.client.MinecraftClient.getInstance().world;
            return w == null ? 0L : w.getTime();
        };
        // Right-click with an unnamed name tag: open the naming prompt (no anvil needed).
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, world, hand) -> {
            net.minecraft.item.ItemStack held = player.getStackInHand(hand);
            if (world.isClient && held.isOf(net.minecraft.item.Items.NAME_TAG) && !held.hasCustomName()) {
                net.minecraft.client.MinecraftClient.getInstance().setScreen(
                        new net.unbeta.content.client.nametag.NameTagScreen(hand));
                return net.minecraft.util.TypedActionResult.success(held);
            }
            return net.minecraft.util.TypedActionResult.pass(net.minecraft.item.ItemStack.EMPTY);
        });
        net.unbeta.content.client.corruption.CorruptionRenderers.register();
        // Sullied chunk list from the server -> client, for surface spores.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                net.unbeta.content.zombie.SulliedChunkSync.CHANNEL,
                (client, handler, buf, responseSender) -> {
                    int n = buf.readVarInt();
                    java.util.Set<Long> chunks = new java.util.HashSet<>();
                    for (int i = 0; i < n; i++) chunks.add(buf.readLong());
                    client.execute(() ->
                            net.unbeta.content.client.zombie.SulliedChunksClient.set(chunks));
                });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> net.unbeta.content.client.zombie.SulliedChunksClient.clear());
        net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlock(
                net.unbeta.content.obsidiandoor.ObsidianDoorRegistry.OBSIDIAN_DOOR,
                net.minecraft.client.render.RenderLayer.getCutout());
        net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlocks(
                net.minecraft.client.render.RenderLayer.getCutout(),
                net.unbeta.content.rails.CrossingRails.CROSSING, net.unbeta.content.rails.CrossingRails.POWERED_CROSSING);
        // Unbeta's minecarts: chassis, bodies, and bodies on chassis.
        net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry.registerModelLayer(
                net.unbeta.content.client.cart.CartRendering.CHASSIS_LAYER, net.unbeta.content.client.cart.CartRendering::chassisModel);
        net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry.registerModelLayer(
                net.unbeta.content.client.cart.CartRendering.BODY_LAYER, net.unbeta.content.client.cart.CartRendering::bodyModel);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(net.unbeta.content.cart.Carts.CHASSIS, net.unbeta.content.client.cart.UnbetaCartRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(net.unbeta.content.cart.Carts.CART, net.unbeta.content.client.cart.UnbetaCartRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(net.unbeta.content.cart.Carts.CHEST_CART, net.unbeta.content.client.cart.UnbetaCartRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(net.unbeta.content.cart.Carts.FURNACE_CART, net.unbeta.content.client.cart.UnbetaCartRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(net.unbeta.content.cart.Carts.BODY, net.unbeta.content.client.cart.MinecartBodyRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                net.unbeta.content.clambox.ClamboxRegistry.PEARL_ENTITY,
                ctx -> new net.minecraft.client.render.entity.FlyingItemEntityRenderer<>(ctx));
        net.fabricmc.fabric.api.client.screenhandler.v1.ScreenRegistry.register(
                net.unbeta.content.clambox.ClamboxRegistry.CLAMBOX_SCREEN_HANDLER,
                net.unbeta.content.client.clambox.ClamboxScreen::new);
        net.minecraft.client.item.ModelPredicateProviderRegistry.register(
            net.unbeta.content.lockey.LockeyRegistry.LOCKEY,
            new net.minecraft.util.Identifier("unbeta", "bound"),
            (stack, world, entity, seed) ->
                net.unbeta.content.lockey.LockeyItem.isBound(stack) ? 1.0F : 0.0F);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                net.unbeta.content.unmason.UnmasonRegistry.UNMASON,
                net.unbeta.content.client.unmason.UnmasonRenderer::new);
        net.unbeta.content.torch.TorchClient.register();
        net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry.registerModelLayer(
                net.unbeta.content.unlikelike.UnlikeLikeRenderer.LAYER,
                net.unbeta.content.unlikelike.UnlikeLikeModel::getTexturedModelData);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                net.unbeta.content.unlikelike.UnlikeLikeRegistry.UNLIKE_LIKE,
                net.unbeta.content.unlikelike.UnlikeLikeRenderer::new);
        net.unbeta.content.boomspore.BoomSporeClient.register();
        if (UnbetaContent.OBSIDIAN_FIRE != null) {
            BlockRenderLayerMap.INSTANCE.putBlock(
                    UnbetaContent.OBSIDIAN_FIRE, RenderLayer.getCutout());
        }
    }
}
