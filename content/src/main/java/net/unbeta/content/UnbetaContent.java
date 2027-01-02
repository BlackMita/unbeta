package net.unbeta.content;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.ItemGroups;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.MapColor;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;
import net.unbeta.content.block.ObsidianFireBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Phase 2 content initializer. Registers new blocks/items and wires behaviour.
 * Separate from ContentRules (which only registers rule overrides via a different
 * entrypoint).
 */
public final class UnbetaContent implements ModInitializer {

    public static final String MOD_ID = "unbeta";
    public static final Logger LOG = LoggerFactory.getLogger("UnbetaContent-Main");

    public static final Identifier OBSIDIAN_FIRE_ID = new Identifier(MOD_ID, "obsidian_fire");

    public static ObsidianFireBlock OBSIDIAN_FIRE;

    @Override
    public void onInitialize() {
        OBSIDIAN_FIRE = Registry.register(
                Registries.BLOCK,
                OBSIDIAN_FIRE_ID,
                new ObsidianFireBlock(
                        AbstractBlock.Settings.create()
                                .mapColor(MapColor.BRIGHT_RED)
                                .noCollision()
                                .breakInstantly()
                                .luminance(state -> 15)
                                .sounds(BlockSoundGroup.WOOL)
                                .pistonBehavior(PistonBehavior.DESTROY)
                                .replaceable()
                                .dropsNothing()
                )
        );

        LOG.info("Registered {} (obsidian-exclusive coloured fire).", OBSIDIAN_FIRE_ID);

        // Unbeta torches (Phase 2 lighting tech-tree, tier 0).
        net.unbeta.content.torch.UnbetaTorchRegistry.register();
        net.unbeta.content.torch.TorchBurnout.register();
        net.unbeta.content.torch.UnbetaTorchItemBurnout.register();
        net.unbeta.content.torch.TorchLightingHooks.register();
        net.unbeta.content.torch.TorchDousing.register();
        net.unbeta.content.worldgen.CaveMinecarts.register();
        net.unbeta.content.copper.CopperItems.register();
        net.unbeta.content.train.Trains.register();
        net.unbeta.content.bucket.BucketItems.register();
        net.unbeta.content.creative.CreativeTrims.register();
        net.unbeta.content.burntchest.BurntChests.register();
        net.unbeta.content.lockey.CarryOnCompat.register();
        net.unbeta.content.mimic.MimicChests.register();
        net.unbeta.content.mimic.MimicLocks.register();
        net.unbeta.content.skyhold.Skyhold.register();
        net.unbeta.content.skyhold.SkyholdFog.register();
        net.unbeta.content.enderpost.EnderpostRegistry.register();
        net.unbeta.content.darkhold.Darkhold.register();
        net.unbeta.content.enderman.EndermanMending.register();
        net.unbeta.content.dye.DyedBlocks.register();
        net.unbeta.content.dye.Paintbrush.register();
        net.unbeta.content.goldreath.GoldreathRegistry.register();
        net.unbeta.content.arrow.HeavenArrows.register();
        LOG.info("Registered Unbeta torches.");

        // Glowsand: luminous gravity-affected block. Smelts to glowstone.
        net.minecraft.block.Block glowsand = net.minecraft.registry.Registry.register(
                net.minecraft.registry.Registries.BLOCK,
                new net.minecraft.util.Identifier("unbeta", "glowsand"),
                new net.unbeta.content.block.GlowsandBlock(
                        net.minecraft.block.AbstractBlock.Settings.create()
                                .mapColor(net.minecraft.block.MapColor.YELLOW)
                                .strength(0.5F)
                                .sounds(net.minecraft.sound.BlockSoundGroup.SAND)
                                .luminance(state -> 15)));
        net.minecraft.item.Item glowsandItem = net.minecraft.registry.Registry.register(
                net.minecraft.registry.Registries.ITEM,
                new net.minecraft.util.Identifier("unbeta", "glowsand"),
                new net.minecraft.item.BlockItem(glowsand,
                        new net.minecraft.item.Item.Settings()));
        // Add to creative building blocks tab
        ItemGroupEvents.modifyEntriesEvent(net.minecraft.item.ItemGroups.FUNCTIONAL)
                .register(entries -> entries.add(glowsandItem));
        LOG.info("Registered Glowsand.");

        // Unbeta Jack o'Lanterns (Phase 2 lighting tier 1.5 - semi-permanent, waterproof).
        net.unbeta.content.jackolantern.JackOLanternRegistry.register();
        net.unbeta.content.jackolantern.JackOLanternBurnout.register();
        net.unbeta.content.jackolantern.JackOLanternBlockSync.register();
        net.unbeta.content.jackolantern.JackOLanternItemBurnout.register();
        LOG.info("Registered Unbeta Jack o\'Lanterns.");

        // Boom Spore: creeper-planted grenade, throwable like snowball.
        net.unbeta.content.boomspore.BoomSporeRegistry.register();
        LOG.info("Registered Boom Spore.");

        // Bone Pile: skeleton death remnant with 9-slot inventory, respawns after 20s.
        net.unbeta.content.skeleton.BonePileRegistry.register();
        net.unbeta.content.skeleton.BonePileRespawn.register();
        // Empty-handed skeletons hold you in place instead of punching; hit them to break free.
        net.unbeta.content.skeleton.SkeletonGrip.register();
        // Taser: darts on a line; stuns mobs and players (never bare skeletons), through touch and joined copper.
        net.unbeta.content.taser.Taser.register();
        net.unbeta.content.taser.CopperLightning.register();
        net.unbeta.content.taser.TazeEntity.register();
        net.unbeta.content.taser.TazeSpawner.register();
        // Iron blocks soak up lava and become Heated Iron Blocks that cool over 3 minutes.
        net.unbeta.content.heatediron.HeatedIron.register();
        // Gold blocks ward off zombies; diamond blocks mend diamond gear.
        net.unbeta.content.metal.GoldWard.register();
        net.unbeta.content.metal.DiamondRepair.register();
        net.unbeta.content.gunpowder.Gunpowder.register();
        // Charcoal is gone (it was coal by another name): any that drops turns into coal.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof net.minecraft.entity.ItemEntity drop && drop.getStack().isOf(net.minecraft.item.Items.CHARCOAL)) {
                drop.setStack(new net.minecraft.item.ItemStack(net.minecraft.item.Items.COAL, drop.getStack().getCount()));
            }
        });
        // Coal Blocks don't burn away: fire sits on top of them for ever, as on netherrack.
        net.fabricmc.fabric.api.registry.FlammableBlockRegistry.getDefaultInstance().add(net.minecraft.block.Blocks.COAL_BLOCK, 0, 0);
        net.unbeta.content.glow.Glow.register();
        net.unbeta.content.island.Island.register();
        net.unbeta.content.island.Continents.register();
        net.unbeta.content.cube.Cube.register();
        net.unbeta.content.cube.CubeLoadProbe.register();
        net.unbeta.content.gravity.HeavyCore.register();
        net.unbeta.content.striker.RedstoneStriker.register();
        net.unbeta.content.cart.Carts.register();
        net.unbeta.content.chainmail.CopperChainmail.register();
        net.unbeta.content.honey.Honey.register();
        net.unbeta.content.train.TrainEdgeTest.register();
        net.unbeta.content.lag.LagReport.register();
        LOG.info("Registered Bone Pile.");

        // Sullied chunks: zombie death marks chunk, rising zombie spawns on next player entry.
        net.unbeta.content.zombie.SulliedChunkTick.register();
        LOG.info("Sullied chunk system registered.");

        // Overworld rail network: deterministic grid of tunnels and surface trails.
        net.unbeta.content.rails.RailRegistry.register();
        LOG.info("Registered rail network.");

        // Stripped logs drop their unstripped variant when broken.
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register(
            (world, player, pos, state, blockEntity) -> {
                if (world.isClient) return;
                var block = state.getBlock();
                net.minecraft.item.ItemStack drop = null;
                // (Stripped oak, birch and spruce logs: their loot tables drop the log, whatever
                // mined them, gold tools too. Painted stripped logs stay painted to a gold tool.)
                if (block == net.minecraft.block.Blocks.STRIPPED_JUNGLE_LOG)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.JUNGLE_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_ACACIA_LOG)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.ACACIA_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_DARK_OAK_LOG)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.DARK_OAK_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_MANGROVE_LOG)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.MANGROVE_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_CHERRY_LOG)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.CHERRY_LOG);
                // Stripped wood variants also drop their log
                else if (block == net.minecraft.block.Blocks.STRIPPED_OAK_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.OAK_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_SPRUCE_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.SPRUCE_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_BIRCH_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.BIRCH_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_JUNGLE_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.JUNGLE_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_ACACIA_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.ACACIA_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_DARK_OAK_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.DARK_OAK_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_MANGROVE_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.MANGROVE_LOG);
                else if (block == net.minecraft.block.Blocks.STRIPPED_CHERRY_WOOD)
                    drop = new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.CHERRY_LOG);
                if (drop != null) {
                    net.minecraft.block.Block.dropStack(world, pos, drop);
                }
            });
        LOG.info("Stripped log drop hook registered.");

        // Bundled datapacks: auto-install into every new world's datapacks folder.
        net.unbeta.content.datapack.BundledDatapackInstaller.register();
        LOG.info("Bundled datapack installer registered.");

        // Unlike-Like: gelatinous item-stealing hostile mob.
        net.unbeta.content.unlikelike.UnlikeLikeSounds.register();
        net.unbeta.content.unlikelike.UnlikeLikeRegistry.register();
        LOG.info("Unlike-Like registered.");

        // Gold sword: clear chunk sully + drop zombie gear on kill
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register(
            (entity, damageSource) -> {
                var attacker = damageSource.getAttacker();
                if (!(attacker instanceof net.minecraft.entity.player.PlayerEntity player)) return;
                if (!player.getMainHandStack().isOf(net.minecraft.item.Items.GOLDEN_SWORD)) return;
                if (entity.getWorld().isClient) return;
                net.minecraft.server.world.ServerWorld sw =
                    (net.minecraft.server.world.ServerWorld) entity.getWorld();
                // Gold kill no longer wipes the chunk: this death simply isn't remembered
                // (ZombieSulliedMixin), while the chunk's other deaths still rise.
                if (entity instanceof net.minecraft.entity.mob.ZombieEntity zombie
                        && !(entity instanceof net.unbeta.content.corruption.RevenantEntity)) {
                    // (a revenant already drops all its gear - copying it here would duplicate)
                    for (net.minecraft.entity.EquipmentSlot slot :
                            net.minecraft.entity.EquipmentSlot.values()) {
                        net.minecraft.item.ItemStack gear = zombie.getEquippedStack(slot);
                        if (!gear.isEmpty()) {
                            net.minecraft.block.Block.dropStack(sw, entity.getBlockPos(), gear.copy());
                        }
                    }
                }
            });
        LOG.info("Gold sword effects registered.");

        // Unmason: register entity + distance-scaled zombie swap
        net.unbeta.content.unmason.UnmasonRegistry.register();

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register(
            (entity, world) -> {
                if (!(entity instanceof net.minecraft.entity.mob.ZombieEntity zombie)) return;
                // Plain zombies only. A drowned is a ZombieEntity too, so a zombie converting
                // underwater (drowned are soft-removed) was being rolled into an Unmason.
                if (zombie.getType() != net.minecraft.entity.EntityType.ZOMBIE) return;
                if (entity instanceof net.unbeta.content.unmason.UnmasonEntity) return;
                // A revenant carries a player's inventory - never swap it out.
                if (entity instanceof net.unbeta.content.corruption.RevenantEntity) return;
                // SulliedChunkTick already decided zombie-vs-Unmason before spawning either
                // one; it tags its own zombie so this listener doesn't re-roll on top of it.
                if (zombie.getCommandTags().contains("unbeta_presorted")) return;
                if (!(world instanceof net.minecraft.server.world.ServerWorld)) return;
                net.minecraft.server.world.ServerWorld sw = (net.minecraft.server.world.ServerWorld) world;

                if (!net.unbeta.content.unmason.UnmasonOdds.rollUnmason(sw, zombie.getBlockPos())) {
                    // Rolled once and stayed a zombie: never roll again. This fires on every
                    // load, so without the mark a zombie re-rolled each time its chunk reloaded.
                    zombie.addCommandTag("unbeta_presorted");
                    return;
                }

                net.unbeta.content.unmason.UnmasonEntity unmason =
                    net.unbeta.content.unmason.UnmasonRegistry.UNMASON.create(sw);
                if (unmason == null) return;
                unmason.refreshPositionAndAngles(zombie.getX(), zombie.getY(), zombie.getZ(),
                        zombie.getYaw(), zombie.getPitch());
                sw.spawnEntity(unmason);
                zombie.discard();
            });
        net.unbeta.content.zombie.RisingMob.register();
        net.unbeta.content.zombie.SulliedChunkSync.register();
        net.unbeta.content.corruption.CorruptionRegistry.register();
        net.unbeta.content.corruption.SearedFlesh.register();
        net.unbeta.content.corruption.CorruptionSpread.register();
        net.unbeta.content.corruption.Zombification.register();
        net.unbeta.content.corruption.RevenantEntity.registerDeathHook();
        net.unbeta.content.spider.SpiderBabies.register();
        net.unbeta.content.spider.Spiders.register();
        net.unbeta.content.bee.BeeSwarms.register();
        net.unbeta.content.sawdust.Sawdust.register();
        net.unbeta.content.termite.Termites.register();
        net.unbeta.content.endersnail.Endersnails.register();
        net.unbeta.content.magnet.Magnets.register();
        net.unbeta.content.specs.Enderspecs.register();
        // Haunted Villages: the stronghold that is an abandoned village, its Stalkers and its Blood Totem.
        net.unbeta.content.haunted.BloodTotem.register();
        net.unbeta.content.haunted.StalkerEntity.register();
        net.unbeta.content.haunted.HauntedVillages.register();
        // Iceholds: the snowbound sister of the Skyhold, the Freeze, Freeze Rods and Freezicles.
        net.unbeta.content.icehold.Icehold.register();
        net.unbeta.content.worldgen.WorldScrub.register();
        net.unbeta.content.serpent.BoneSerpents.register();
        net.unbeta.content.burnhold.Burnholds.register();
        net.unbeta.content.nametag.NameTagNaming.register();
        net.unbeta.content.stronghold.StrongholdDebugCommand.register();
        net.unbeta.content.stronghold.BreachHooks.register();
        net.unbeta.content.stronghold.StrongholdRepairs.register();
        net.unbeta.content.zombie.SulliedDebugCommand.register();
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents
            .modifyEntriesEvent(net.minecraft.item.ItemGroups.FOOD_AND_DRINK)
            .register(entries -> entries.add(net.unbeta.content.corruption.SearedFlesh.ITEM));
        LOG.info("Unmason registered.");

        // Lockey
        net.unbeta.content.lockey.LockeyRegistry.register();
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents
            .modifyEntriesEvent(net.minecraft.item.ItemGroups.TOOLS)
            .register(entries -> entries.add(net.unbeta.content.lockey.LockeyRegistry.LOCKEY));
        // Lockey: right-click a chest to lock/unlock it
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register(
            (player, world, hand, hit) -> {
                if (world.isClient) return net.minecraft.util.ActionResult.PASS;
                net.minecraft.item.ItemStack held = player.getStackInHand(hand);
                if (!net.unbeta.content.lockey.LockeyItem.isLockey(held))
                    return net.minecraft.util.ActionResult.PASS;

                net.minecraft.util.math.BlockPos pos = hit.getBlockPos();
                if (!(world.getBlockState(pos).getBlock() instanceof net.minecraft.block.ChestBlock))
                    return net.minecraft.util.ActionResult.PASS;

                net.minecraft.server.world.ServerWorld sw =
                    (net.minecraft.server.world.ServerWorld) world;
                java.util.UUID myId = net.unbeta.content.lockey.LockeyItem.getOrCreateId(held);
                java.util.UUID owner = net.unbeta.content.lockey.LockeyState.chestLockedBy(sw, pos);

                if (owner == null) {
                    // Unlocked chest: only an unbound Lockey can claim it.
                    if (net.unbeta.content.lockey.LockeyItem.isBound(held))
                        return net.minecraft.util.ActionResult.PASS;
                    net.unbeta.content.lockey.LockeyState.lockChest(sw, pos, myId);
                    net.unbeta.content.lockey.LockeyItem.bind(held, pos);
                    world.playSound(null, pos,
                        net.unbeta.content.lockey.LockeyRegistry.CHEST_LOCKED,
                        net.minecraft.sound.SoundCategory.BLOCKS, 0.8F, 1.0F);
                    return net.minecraft.util.ActionResult.SUCCESS;
                }

                if (owner.equals(myId)) {
                    // Our own chest: unlock and return the key to keylock form.
                    net.unbeta.content.lockey.LockeyState.unlockChest(sw, pos);
                    net.unbeta.content.lockey.LockeyItem.unbind(held);
                    world.playSound(null, pos,
                        net.unbeta.content.lockey.LockeyRegistry.CHEST_UNLOCKED,
                        net.minecraft.sound.SoundCategory.BLOCKS, 0.8F, 1.0F);
                    return net.minecraft.util.ActionResult.SUCCESS;
                }

                // Someone else's chest - fall through to the deny handler.
                return net.minecraft.util.ActionResult.PASS;
            });

        // Lockey 'where is my chest': shown only by the item-use handler below, which runs
        // only when nothing else claimed the click - so a furnace (etc.) opens instead.


        // Lockey: deny opening a locked chest, and report where its key is.
        // Registered after the lock handler so the key-holder's unlock wins first.
        // Lockey keyonly: right-click AIR (or anything) shows the bound chest's coords.
        // UseBlockCallback only fires on blocks; this covers clicking empty space.
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register(
            (player, world, hand) -> {
                net.minecraft.item.ItemStack held = player.getStackInHand(hand);
                if (world.isClient || !net.unbeta.content.lockey.LockeyItem.isLockey(held)
                        || !net.unbeta.content.lockey.LockeyItem.isBound(held)) {
                    return net.minecraft.util.TypedActionResult.pass(held);
                }
                net.minecraft.server.world.ServerWorld sw = (net.minecraft.server.world.ServerWorld) world;
                java.util.UUID myId = net.unbeta.content.lockey.LockeyItem.getId(held);
                net.unbeta.content.lockey.LockeyChestFinder.Where where =
                        net.unbeta.content.lockey.LockeyChestFinder.find(sw, myId, held);
                net.minecraft.util.math.BlockPos chest = where == null ? null : where.pos();
                net.minecraft.text.Text msg;
                if (net.unbeta.content.lockey.LockeyState.isRevoked(sw, myId)) {
                    msg = net.minecraft.text.Text.literal("This key's lock was destroyed.")
                            .formatted(net.minecraft.util.Formatting.RED);
                } else if (chest != null) {
                    msg = net.unbeta.content.cube.CubeCoords.line(
                            sw.getBlockState(chest).getBlock() instanceof net.minecraft.block.DoorBlock ? "Door at " : "Chest at ", sw, chest)
                            .append(where.carried() ? " (being carried)" : "")
                            .formatted(net.minecraft.util.Formatting.YELLOW);
                } else {
                    return net.minecraft.util.TypedActionResult.pass(held);
                }
                // Once per chat fade (~10 s) per player, so holding the key can't flood chat.
                if (!net.unbeta.content.lockey.LockeyHintCooldown.ready(player, world.getTime()))
                    return net.minecraft.util.TypedActionResult.pass(held);
                player.sendMessage(msg, false);
                return net.minecraft.util.TypedActionResult.success(held, false);
            });

        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register(
            (player, world, hand, hit) -> {
                if (world.isClient) return net.minecraft.util.ActionResult.PASS;
                net.minecraft.util.math.BlockPos pos = hit.getBlockPos();
                if (!(world.getBlockState(pos).getBlock() instanceof net.minecraft.block.ChestBlock))
                    return net.minecraft.util.ActionResult.PASS;

                net.minecraft.server.world.ServerWorld sw =
                    (net.minecraft.server.world.ServerWorld) world;
                java.util.UUID owner = net.unbeta.content.lockey.LockeyState.chestLockedBy(sw, pos);
                if (owner == null) return net.minecraft.util.ActionResult.PASS;

                // If the player is holding the matching key, the earlier handler
                // already unlocked it; nothing to deny.
                net.minecraft.item.ItemStack held = player.getStackInHand(hand);
                if (net.unbeta.content.lockey.LockeyItem.isLockey(held)) {
                    java.util.UUID heldId = net.unbeta.content.lockey.LockeyItem.getId(held);
                    if (heldId != null && heldId.equals(owner))
                        return net.minecraft.util.ActionResult.PASS;
                }

                // Carry On's pick-up gesture: carrying a locked chest away is allowed - the lock goes with it.
                if (net.unbeta.content.lockey.CarryOnCompat.tryCarry(player, sw, pos))
                    return net.minecraft.util.ActionResult.SUCCESS;

                world.playSound(null, pos,
                    net.unbeta.content.lockey.LockeyRegistry.CHEST_DENY,
                    net.minecraft.sound.SoundCategory.BLOCKS, 0.8F, 1.0F);

                net.minecraft.util.math.BlockPos keyPos =
                    net.unbeta.content.lockey.LockeyLocator.find(sw, owner);
                net.minecraft.text.Text msg;
                if (keyPos != null) {
                    msg = net.unbeta.content.cube.CubeCoords.line("Key is at ", sw, keyPos)
                        .formatted(net.minecraft.util.Formatting.GOLD);
                } else {
                    net.minecraft.util.math.BlockPos seen =
                        net.unbeta.content.lockey.LockeyState.lastSeen(sw, owner);
                    if (net.unbeta.content.lockey.LockeyState.isRevoked(sw, owner)) {
                        msg = net.minecraft.text.Text.literal("Will never unlock.")
                            .formatted(net.minecraft.util.Formatting.RED);
                    } else if (seen != null) {
                        msg = net.unbeta.content.cube.CubeCoords.line("Key last seen at ", sw, seen)
                            .formatted(net.minecraft.util.Formatting.GOLD);
                    } else {
                        msg = net.minecraft.text.Text.literal("Key location unknown.")
                            .formatted(net.minecraft.util.Formatting.GOLD);
                    }
                }
                player.sendMessage(msg, false);

                return net.minecraft.util.ActionResult.SUCCESS; // consume: chest stays shut
            });

        // Lockey: a destroyed chest must release its lock, or the POSITION stays
        // marked and any chest later placed there is born locked.
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register(
            (world, player, pos, state, blockEntity) -> {
                if (!(world instanceof net.minecraft.server.world.ServerWorld sw)) return;
                if (!(state.getBlock() instanceof net.minecraft.block.ChestBlock)) return;
                // Clear this position and, if it was a double chest, its partner too.
                // otherHalf() reads the block state, which is already gone by AFTER, so
                // clear all four horizontal neighbours that still hold THIS key's id.
                java.util.UUID owner = net.unbeta.content.lockey.LockeyState.lockedBy(sw, pos);
                net.unbeta.content.lockey.LockeyState.unlock(sw, pos);
                // The key outlives its chest; retire it so it reports honestly.
                if (owner != null) net.unbeta.content.lockey.LockeyState.revoke(sw, owner);
                if (owner != null) {
                    for (net.minecraft.util.math.Direction d
                            : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
                        net.minecraft.util.math.BlockPos n = pos.offset(d);
                        if (owner.equals(net.unbeta.content.lockey.LockeyState.lockedBy(sw, n))
                                && !(sw.getBlockState(n).getBlock()
                                        instanceof net.minecraft.block.ChestBlock)) {
                            net.unbeta.content.lockey.LockeyState.unlock(sw, n);
                        }
                    }
                }
            });

        net.unbeta.content.lockey.LockeySweep.register();
        net.unbeta.content.lockey.LockeyDoors.register();
        net.unbeta.content.light.Beacons.register();
        LOG.info("Lockey registered.");

        net.unbeta.content.clambox.ClamboxRegistry.register();
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents
            .modifyEntriesEvent(net.minecraft.item.ItemGroups.FUNCTIONAL)
            .register(entries -> entries.add(net.unbeta.content.clambox.ClamboxRegistry.CLAMBOX_ITEM));
        LOG.info("Clambox registered.");

        net.unbeta.content.obsidiandoor.ObsidianDoorRegistry.register();
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents
            .modifyEntriesEvent(net.minecraft.item.ItemGroups.FUNCTIONAL)
            .register(entries -> entries.add(
                net.unbeta.content.obsidiandoor.ObsidianDoorRegistry.OBSIDIAN_DOOR_ITEM));
        LOG.info("Obsidian Door registered.");
        net.unbeta.content.clambox.ClamboxSpawner.register();

        // Brewing stands generate in villages but potions are removed from Unbeta.
        // Block the GUI from opening so right-clicking does nothing.
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register(
            (player, world, hand, hit) -> {
                var block = world.getBlockState(hit.getBlockPos()).getBlock();
                if (block instanceof net.minecraft.block.BrewingStandBlock
                        || block instanceof net.minecraft.block.BlastFurnaceBlock
                        || block instanceof net.minecraft.block.LecternBlock
                        || block instanceof net.minecraft.block.LoomBlock
                        || block instanceof net.minecraft.block.CartographyTableBlock
                        || block instanceof net.minecraft.block.GrindstoneBlock
                        || block instanceof net.minecraft.block.BarrelBlock) {
                    return net.minecraft.util.ActionResult.FAIL;
                }
                return net.minecraft.util.ActionResult.PASS;
            });

        // Squid swap: 1 in 4 squids becomes an Unlike Like on spawn
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register(
            (entity, world) -> {
                if (!(entity instanceof net.minecraft.entity.passive.SquidEntity squid)) return;
                if (squid.getRandom().nextInt(5) != 0) return;
                net.unbeta.content.unlikelike.UnlikeLikeEntity ul =
                    net.unbeta.content.unlikelike.UnlikeLikeRegistry.UNLIKE_LIKE.create(world);
                if (ul == null) return;
                ul.refreshPositionAndAngles(squid.getX(), squid.getY(), squid.getZ(),
                        squid.getYaw(), squid.getPitch());
                world.spawnEntity(ul);
                squid.discard();
            });

        // Block all player interaction while grabbed by Unlike-Like
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register(
            (player, world, hand, entity, hitResult) -> {
                for (var e : world.getEntitiesByClass(
                        net.unbeta.content.unlikelike.UnlikeLikeEntity.class,
                        player.getBoundingBox().expand(3), ul -> ul.grabbedPlayer == player)) {
                    return net.minecraft.util.ActionResult.FAIL;
                }
                return net.minecraft.util.ActionResult.PASS;
            });
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register(
            (player, world, hand, hitResult) -> {
                for (var e : world.getEntitiesByClass(
                        net.unbeta.content.unlikelike.UnlikeLikeEntity.class,
                        player.getBoundingBox().expand(3), ul -> ul.grabbedPlayer == player)) {
                    return net.minecraft.util.ActionResult.FAIL;
                }
                return net.minecraft.util.ActionResult.PASS;
            });

        // Remove netherite cloud boots from creative menu
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.MODIFY_ENTRIES_ALL.register((group, entries) -> {
            entries.getDisplayStacks().removeIf(stack ->
                stack.getItem().toString().contains("netherite_cloud_boots"));
        });

        // Lit torch melee: 50% chance to set mob on fire for 4 seconds when struck.
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register(
            (player, world, hand, entity, hitResult) -> {
                if (world.isClient) return net.minecraft.util.ActionResult.PASS;
                net.minecraft.item.ItemStack held = player.getStackInHand(hand);
                boolean litTorch = net.unbeta.content.torch.TorchItems.isLitTorch(held)
                        || net.unbeta.content.jackolantern.JackOLanternItems.isLit(held);
                if (litTorch && entity instanceof net.minecraft.entity.LivingEntity
                        && world.random.nextFloat() < 0.5F) {
                    entity.setOnFireFor(4);
                }
                return net.minecraft.util.ActionResult.PASS;
            });

        // Furnace ignition: must right-click with flint+steel or lit torch to start.
        // Right-clicking a lit furnace with an unlit torch lights the torch.
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            var state = world.getBlockState(hit.getBlockPos());
            if (!(state.getBlock() instanceof net.minecraft.block.AbstractFurnaceBlock)) {
                return net.minecraft.util.ActionResult.PASS;
            }
            net.minecraft.item.ItemStack held = player.getStackInHand(hand);
            boolean isIgniter = held.isOf(net.minecraft.item.Items.FLINT_AND_STEEL)
                    || net.unbeta.content.torch.TorchItems.isLitTorch(held)
                    || net.unbeta.content.jackolantern.JackOLanternItems.isLit(held);
            boolean isUnlitTorch = net.unbeta.content.torch.TorchItems.isUnlitTorch(held);
            boolean isUnlitJol = net.unbeta.content.jackolantern.JackOLanternItems.isUnlit(held);
            boolean furnaceLit = state.get(net.minecraft.block.AbstractFurnaceBlock.LIT);

            // Unlit torch + lit furnace → light the torch
            if ((isUnlitTorch || isUnlitJol) && furnaceLit) {
                if (!world.isClient) {
                    if (isUnlitTorch) {
                        net.unbeta.content.torch.TorchItems.lightOneFromStack(player, hand, world.getTime());
                    } else {
                        player.setStackInHand(hand,
                            net.unbeta.content.jackolantern.JackOLanternItems.createLit(held, world.getTime()));
                    }
                }
                return net.minecraft.util.ActionResult.SUCCESS;
            }

            // Igniter + unlit furnace → ignite it
            if (isIgniter && !furnaceLit) {
                if (!world.isClient) {
                    // Mark this furnace as ignited so getFuelTime will work
                    net.unbeta.content.furnace.FurnaceIgnitionTracker.ignite(hit.getBlockPos());
                    if (held.isOf(net.minecraft.item.Items.FLINT_AND_STEEL)
                            && !player.getAbilities().creativeMode) {
                        held.damage(1, player, p2 -> p2.sendToolBreakStatus(hand));
                    }
                }
                return net.minecraft.util.ActionResult.SUCCESS;
            }
            return net.minecraft.util.ActionResult.PASS;
        });

        // Mining hierarchy: stone/obsidian indestructible without correct tool.
        // Using PlayerBlockBreakEvents.BEFORE (returns false = cancel break entirely)
        // so the block never becomes air — true "indestructible" illusion.
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register(
            (world, player, pos, state, blockEntity) -> {
                // Locked chests: siege rules apply before anything else, and are NOT
                // bypassed by creative - forcing a lock is meant to cost time.
                if (world instanceof net.minecraft.server.world.ServerWorld lsw
                        && state.getBlock() instanceof net.minecraft.block.ChestBlock) {
                    if (!net.unbeta.content.lockey.LockeySiege.onBreak(lsw, player, pos))
                        return false;
                }

                // Creative mode bypasses all reform rules (same as bedrock)
                if (player.getAbilities().creativeMode) return true;
                net.minecraft.item.ItemStack tool = player.getMainHandStack();

                // Stone/deepslate: needs iron+ pickaxe
                if (state.isIn(net.minecraft.registry.tag.BlockTags.NEEDS_IRON_TOOL)) {
                    boolean hasIron = tool.isOf(net.minecraft.item.Items.IRON_PICKAXE)
                            || tool.isOf(net.minecraft.item.Items.DIAMOND_PICKAXE)
                            || tool.isOf(net.minecraft.item.Items.NETHERITE_PICKAXE)
                            || tool.isOf(net.minecraft.item.Items.GOLDEN_PICKAXE);
                    if (!hasIron) return false; // cancel - block stays
                }

                // Obsidian: needs diamond pickaxe
                if (state.isIn(net.minecraft.registry.tag.BlockTags.NEEDS_DIAMOND_TOOL)) {
                    boolean hasDiamond = tool.isOf(net.minecraft.item.Items.DIAMOND_PICKAXE)
                            || tool.isOf(net.minecraft.item.Items.NETHERITE_PICKAXE);
                    if (!hasDiamond) return false; // cancel - block stays
                }

                return true; // allow break
            });

        // When obsidian is mined, remove any fire block above it.
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register(
            (world, player, pos, state, blockEntity) -> {
                // Gold pickaxe on stone: manually drop stone block
                if (player.getMainHandStack().isOf(net.minecraft.item.Items.GOLDEN_PICKAXE)
                        && state.isIn(net.minecraft.registry.tag.BlockTags.NEEDS_IRON_TOOL)
                        && state.isOf(net.minecraft.block.Blocks.STONE)) {
                    net.minecraft.block.Block.dropStack(world, pos,
                            new net.minecraft.item.ItemStack(net.minecraft.block.Blocks.STONE));
                }
                if (state.isOf(net.minecraft.block.Blocks.OBSIDIAN)
                        || state.isOf(net.minecraft.block.Blocks.CRYING_OBSIDIAN)) {
                    var above = world.getBlockState(pos.up());
                    if (above.getBlock() instanceof net.minecraft.block.AbstractFireBlock) {
                        world.removeBlock(pos.up(), false);
                    }
                }
            });
        // Remove all burnt mod creative entries except the 11 approved burnt-aesthetic blocks.
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.MODIFY_ENTRIES_ALL.register((group, entries) -> {
            entries.getDisplayStacks().removeIf(stack -> {
                var id = net.minecraft.registry.Registries.ITEM.getId(stack.getItem()).toString();
                return id.startsWith("burnt:") && !java.util.Set.of(
                    "burnt:burnt_log", "burnt:burnt_planks", "burnt:burnt_stairs",
                    "burnt:burnt_slab", "burnt:burnt_fence", "burnt:burnt_fencegate",
                    "burnt:burnt_pressure_plate", "burnt:burnt_oak_door",
                    "burnt:burnt_oak_trapdoor", "burnt:burnt_ladder", "burnt:burnt_carpet"
                ).contains(id);
            });
        });

        // TEMP (testing): put the torch in the creative functional-blocks tab so it can be obtained.
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> {
                entries.add(net.unbeta.content.torch.UnbetaTorchRegistry.TORCH_ITEM);
                entries.add(net.unbeta.content.torch.UnbetaTorchRegistry.LIT_TORCH_ITEM);
        });

        // Clutter No More's vertical slabs and steps go in now, while every mod is still adding
        // blocks: on a server Clutter's own moment comes too late. (See compat/ClutterEarly.)
        net.unbeta.content.compat.ClutterEarly.run("at the end of Unbeta's start-up");
    }
}
