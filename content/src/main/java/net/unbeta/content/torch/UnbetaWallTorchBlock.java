package net.unbeta.content.torch;

import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.state.StateManager;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import java.util.List;

public class UnbetaWallTorchBlock extends WallTorchBlock implements BlockEntityProvider {

    public static final net.minecraft.state.property.BooleanProperty LIT = TorchLogic.LIT;

    public UnbetaWallTorchBlock(Settings settings) {
        super(settings, ParticleTypes.FLAME);
        setDefaultState(getDefaultState().with(LIT, false));
    }

    @Override protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
        super.appendProperties(b); b.add(LIT);
    }

    @Nullable @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new UnbetaTorchBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> net.minecraft.block.entity.BlockEntityTicker<T> getTicker(
            World world, BlockState state, net.minecraft.block.entity.BlockEntityType<T> type) {
        if (world.isClient) return null;
        return (w, p, st, be) -> {
            if (be instanceof UnbetaTorchBlockEntity torch) UnbetaTorchBlockEntity.serverTick(w, p, st, torch);
        };
    }

    /** Never placed into lava (it would only be burnt away a moment later). */
    @Nullable @Override
    public BlockState getPlacementState(net.minecraft.item.ItemPlacementContext ctx) {
        if (TorchLogic.isLava(ctx.getWorld(), ctx.getBlockPos())) return null;
        return super.getPlacementState(ctx);
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos,
                              PlayerEntity player, Hand hand, BlockHitResult hit) {
        return TorchLogic.onUse(state, world, pos, player, hand);
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state,
                         @Nullable LivingEntity placer, ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        TorchLogic.onPlaced(world, pos, state, itemStack);
    }

    @Override
    public List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        List<ItemStack> drops = super.getDroppedStacks(state, builder);
        TorchLogic.stampDrops(drops, state, builder.getOptional(LootContextParameters.BLOCK_ENTITY));
        return drops;
    }

    @Override
    public void randomDisplayTick(BlockState state, World world, BlockPos pos, Random random) {
        if (!state.get(LIT)) return;
        Direction dir = state.get(HorizontalFacingBlock.FACING).getOpposite();
        double x = pos.getX() + 0.5 + 0.27 * dir.getOffsetX();
        double y = pos.getY() + 0.7;
        double z = pos.getZ() + 0.5 + 0.27 * dir.getOffsetZ();
        world.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
        world.addParticle(ParticleTypes.FLAME, x, y, z, 0, 0, 0);
    }
}
