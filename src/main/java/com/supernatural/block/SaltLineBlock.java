package com.supernatural.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.enums.WireConnection;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;

import java.util.HashMap;
import java.util.Map;

/** Розсипана сіль: з'єднується в лінії, кути, перехрестя й підіймається по блоках, як редстоун (без сигналу). */
public class SaltLineBlock extends Block {
    public static final MapCodec<SaltLineBlock> CODEC = createCodec(SaltLineBlock::new);
    public static final EnumProperty<WireConnection> LINK_NORTH = Properties.NORTH_WIRE_CONNECTION;
    public static final EnumProperty<WireConnection> LINK_EAST = Properties.EAST_WIRE_CONNECTION;
    public static final EnumProperty<WireConnection> LINK_SOUTH = Properties.SOUTH_WIRE_CONNECTION;
    public static final EnumProperty<WireConnection> LINK_WEST = Properties.WEST_WIRE_CONNECTION;

    private final BlockState dot;
    private final Map<BlockState, VoxelShape> shapes = new HashMap<>();

    public SaltLineBlock(AbstractBlock.Settings settings) {
        super(settings);
        BlockState n = stateManager.getDefaultState();
        for (Direction d : Direction.Type.HORIZONTAL) n = n.with(link(d), WireConnection.NONE);
        dot = n;
        setDefaultState(dot);
        for (BlockState state : stateManager.getStates()) shapes.put(state, shapeOf(state));
    }

    private static EnumProperty<WireConnection> link(Direction d) {
        return switch (d) {
            case NORTH -> LINK_NORTH;
            case SOUTH -> LINK_SOUTH;
            case WEST -> LINK_WEST;
            default -> LINK_EAST;
        };
    }

    private static VoxelShape shapeOf(BlockState state) {
        if (links(state) == 0) return Block.createCuboidShape(4, 0, 4, 12, 3, 12); // купка
        VoxelShape v = Block.createCuboidShape(3, 0, 3, 13, 1, 13);
        for (Direction d : Direction.Type.HORIZONTAL) {
            WireConnection c = state.get(link(d));
            if (c == WireConnection.NONE) continue;
            v = VoxelShapes.union(v, arm(d, 3, 1));
            if (c == WireConnection.UP) v = VoxelShapes.union(v, arm(d, 15, 16));
        }
        return v;
    }

    /** Смуга від краю блока; in = наскільки не доходить до протилежного краю. */
    private static VoxelShape arm(Direction d, double in, double height) {
        double near = in > 3 ? 1 : 13;
        return switch (d) {
            case NORTH -> Block.createCuboidShape(3, 0, 0, 13, height, near);
            case SOUTH -> Block.createCuboidShape(3, 0, 16 - near, 13, height, 16);
            case WEST -> Block.createCuboidShape(0, 0, 3, near, height, 13);
            default -> Block.createCuboidShape(16 - near, 0, 3, 16, height, 13);
        };
    }

    @Override
    protected MapCodec<? extends Block> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(LINK_NORTH, LINK_EAST, LINK_SOUTH, LINK_WEST);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapes.get(state);
    }

    @Override
    protected boolean canPlaceAt(BlockState state, WorldView world, BlockPos pos) {
        return Block.sideCoversSmallSquare(world, pos.down(), Direction.UP);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return connect(ctx.getWorld(), ctx.getBlockPos());
    }

    private boolean salt(BlockView world, BlockPos at) {
        BlockState st = world.getBlockState(at);
        return st.isOf(this);
    }

    private static boolean linked(BlockState state, Direction d) {
        return state.get(link(d)).isConnected();
    }

    private static int links(BlockState state) {
        int n = 0;
        for (Direction d : Direction.Type.HORIZONTAL) if (linked(state, d)) n++;
        return n;
    }

    /** Чи є сіль з цього боку: поруч, на сходинку нижче або вище. */
    private WireConnection find(BlockView world, BlockPos pos, Direction d) {
        BlockPos side = pos.offset(d);
        BlockState wall = world.getBlockState(side);
        boolean open = !world.getBlockState(pos.up()).isSolidBlock(world, pos);
        if (open && salt(world, side.up())) {
            return wall.isSideSolidFullSquare(world, side, d.getOpposite()) ? WireConnection.UP : WireConnection.SIDE;
        }
        if (salt(world, side)) return WireConnection.SIDE;
        return !wall.isSolidBlock(world, side) && salt(world, side.down()) ? WireConnection.SIDE : WireConnection.NONE;
    }

    /** Ті самі правила, що в редстоуну: одне з'єднання витягується в пряму, але самотня сіль — завжди купка, а не хрестик. */
    private BlockState connect(BlockView world, BlockPos pos) {
        BlockState state = dot;
        for (Direction d : Direction.Type.HORIZONTAL) state = state.with(link(d), find(world, pos, d));
        if (links(state) == 0) return state;
        boolean n = linked(state, Direction.NORTH), s = linked(state, Direction.SOUTH);
        boolean e = linked(state, Direction.EAST), w = linked(state, Direction.WEST);
        if (!n && !s) {
            if (!w) state = state.with(LINK_WEST, WireConnection.SIDE);
            if (!e) state = state.with(LINK_EAST, WireConnection.SIDE);
        }
        if (!e && !w) {
            if (!n) state = state.with(LINK_NORTH, WireConnection.SIDE);
            if (!s) state = state.with(LINK_SOUTH, WireConnection.SIDE);
        }
        return state;
    }

    @Override
    protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighborState,
                                                   WorldAccess world, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN) {
            return state.canPlaceAt(world, pos) ? state : Blocks.AIR.getDefaultState();
        }
        if (direction == Direction.UP) return connect(world, pos);
        WireConnection c = find(world, pos, direction);
        return c.isConnected() == linked(state, direction) && links(state) < 4
                ? state.with(link(direction), c)
                : connect(world, pos);
    }

    /** Сіль на сходинку нижче чи вище — не сусід, тож її треба оновити окремо. */
    @Override
    protected void prepare(BlockState state, WorldAccess world, BlockPos pos, int flags, int maxUpdateDepth) {
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos side = pos.offset(d);
            if (!linked(state, d) || salt(world, side)) continue;
            for (BlockPos at : new BlockPos[]{side.down(), side.up()}) {
                if (!salt(world, at)) continue;
                BlockPos from = at.offset(d.getOpposite());
                world.replaceWithStateForNeighborUpdate(d.getOpposite(), world.getBlockState(from), at, from, flags, maxUpdateDepth);
            }
        }
    }
}
