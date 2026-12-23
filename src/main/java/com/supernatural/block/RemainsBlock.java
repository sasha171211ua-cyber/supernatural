package com.supernatural.block;

import com.mojang.serialization.MapCodec;
import com.supernatural.ghost.GhostType;
import com.supernatural.grave.GraveManager;
import com.supernatural.item.ModItems;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ItemActionResult;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** Останки привида. Їх не можна зламати: треба закидати сіллю (5 шт.) і підпалити кресалом, у будь-якому порядку. */
public class RemainsBlock extends Block {
    public static final MapCodec<RemainsBlock> CODEC = createCodec(s -> new RemainsBlock(s, GhostType.NORMAL));
    public static final int SALT_NEEDED = 5;
    public static final IntProperty SALT = IntProperty.of("salt", 0, SALT_NEEDED);
    public static final BooleanProperty LIT = Properties.LIT;
    /** Скільки тіків останки горять без солі, доки не згаснуть (30 с). */
    public static final int BURN_TICKS = 600;
    public final GhostType type;
    private final VoxelShape shape;

    public RemainsBlock(Settings settings, GhostType type) {
        super(settings);
        this.type = type;
        setDefaultState(getDefaultState().with(SALT, 0).with(LIT, false));
        int height = switch (type) { // за висотою 3D-моделі: лежить, купа кісток, сидить
            case PEACEFUL -> 6;
            case NORMAL -> 10;
            case EVIL -> 12;
            case CURSED -> 15;
            case STRONG -> 15;
            case ANCIENT -> 16;
        };
        this.shape = Block.createCuboidShape(2, 0, 1, 14, height, 15);
    }

    @Override
    protected MapCodec<? extends Block> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(SALT, LIT);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shape;
    }

    /** Поставлені вручну (креатив, команда): одразу стають новим захороненням. */
    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onBlockAdded(state, world, pos, oldState, notify);
        if (world instanceof ServerWorld sw && !oldState.isOf(this)) GraveManager.onRemainsPlaced(sw, pos);
    }

    @Override
    protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (world instanceof ServerWorld sw && !newState.isOf(this)) GraveManager.forget(sw, pos.asLong());
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    @Override
    protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos,
                                             PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (stack.isOf(Items.FLINT_AND_STEEL)) {
            if (world instanceof ServerWorld sw && player instanceof ServerPlayerEntity sp) {
                world.playSound(null, pos, SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.BLOCKS, 1.0f, 1.0f);
                stack.damage(1, player, hand == Hand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
                ignite(sw, pos, state, sp);
            }
            return ItemActionResult.success(world.isClient);
        }
        return ItemActionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private void ignite(ServerWorld sw, BlockPos pos, BlockState state, ServerPlayerEntity p) {
        if (state.get(SALT) >= SALT_NEEDED) {
            GraveManager.burn(sw, pos, this, p);
            return;
        }
        if (!state.get(LIT)) {
            sw.setBlockState(pos, state.with(LIT, true), Block.NOTIFY_ALL);
            sw.scheduleBlockTick(pos, this, BURN_TICKS);
        }
        p.sendMessage(Text.translatable("message.supernatural.remains.need_salt", state.get(SALT), SALT_NEEDED), true);
    }

    /** Вогонь без солі нічого не дає і згасає сам. */
    @Override
    protected void scheduledTick(BlockState state, ServerWorld sw, BlockPos pos, Random random) {
        if (!state.get(LIT)) return;
        sw.setBlockState(pos, state.with(LIT, false), Block.NOTIFY_ALL);
        sw.playSound(null, pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.6f, 0.9f);
        sw.spawnParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.25, 0.2, 0.25, 0.01);
    }

    @Override
    public void randomDisplayTick(BlockState state, World world, BlockPos pos, Random random) {
        if (!state.get(LIT)) return;
        if (random.nextInt(12) == 0) {
            world.playSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.BLOCK_FIRE_AMBIENT,
                    SoundCategory.BLOCKS, 1.0f, 0.8f + random.nextFloat() * 0.4f, false);
        }
        world.addParticle(ParticleTypes.SMOKE, pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() + 0.8,
                pos.getZ() + 0.2 + random.nextDouble() * 0.6, 0, 0.03, 0);
    }

    /** Кинута на останки сіль лягає на них; забирається лише те, чого бракує до SALT_NEEDED. */
    public static void absorbSalt(ServerWorld sw, BlockPos pos) {
        BlockState state = sw.getBlockState(pos);
        if (!(state.getBlock() instanceof RemainsBlock remains) || state.get(SALT) >= SALT_NEEDED) return;
        for (ItemEntity item : sw.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(0.3, 0.5, 0.3),
                e -> e.isAlive() && e.getStack().isOf(ModItems.SALT))) {
            int salt = state.get(SALT);
            if (salt >= SALT_NEEDED) return;
            ItemStack rest = item.getStack().copy();
            int taken = Math.min(SALT_NEEDED - salt, rest.getCount());
            rest.decrement(taken);
            PlayerEntity p = item.getOwner() instanceof PlayerEntity thrower ? thrower
                    : sw.getClosestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 32, false);
            if (rest.isEmpty()) item.discard();
            else item.setStack(rest);
            state = state.with(SALT, salt + taken);
            sw.setBlockState(pos, state, Block.NOTIFY_ALL);
            sw.playSound(null, pos, SoundEvents.BLOCK_SAND_PLACE, SoundCategory.BLOCKS, 0.9f, 1.3f);
            sw.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, ModBlocks.SALT_LINE.getDefaultState()),
                    pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 4 + taken * 3, 0.25, 0.15, 0.25, 0.02);
            if (!(p instanceof ServerPlayerEntity sp)) continue;
            boolean full = state.get(SALT) >= SALT_NEEDED;
            sp.sendMessage(Text.translatable("message.supernatural.remains." + (full ? "salted" : "salt"), state.get(SALT), SALT_NEEDED), true);
            if (full && state.get(LIT)) {
                GraveManager.burn(sw, pos, remains, sp);
                return;
            }
        }
    }
}