package com.supernatural.site;

import com.supernatural.block.RemainsBlock;
import com.supernatural.entity.GhostSounds;
import com.supernatural.item.ModItems;
import net.minecraft.block.AbstractCandleBlock;
import net.minecraft.block.BellBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.NoteBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.StringNbtReader;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Одна ділянка поруч із гравцями: імена на камені, дзвін, яма, музика, двері й замкнений підвал. */
public final class Place {
    private static final String NAME_TAG = "supernatural_site_name";
    private static final int SALT = RemainsBlock.SALT_NEEDED;
    /** Мелодія скриньки: півтони від основного тону, -99 — пауза. */
    private static final int[] TUNE = {0, 3, 7, 8, 7, 3, 2, -99, 0, 3, 5, 7, 5, 2, 0, -99, -4, 0, 3, 5, 3, 2, -1, -99};

    public final Site site;
    public final BlockPos origin;
    private final BlockRotation turn, back;
    private final long key;

    private int bellRings, bellWait;
    @Nullable
    private Entity label;
    private boolean labelsCleaned;
    private String labelName = "";
    private int note, noteWait;
    private boolean locked;
    private int lockAge;
    private final Map<BlockPos, BlockState> shell = new HashMap<>();

    Place(Site site, BlockPos origin, BlockRotation turn) {
        this.site = site;
        this.origin = origin;
        this.turn = turn;
        this.back = switch (turn) {
            case CLOCKWISE_90 -> BlockRotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> BlockRotation.CLOCKWISE_90;
            default -> turn;
        };
        this.key = origin.asLong();
    }

    // ---------- координати ----------
    public BlockPos at(BlockPos local) {
        return origin.add(local.rotate(turn));
    }

    private BlockPos at(int x, int y, int z) {
        return at(new BlockPos(x, y, z));
    }

    private BlockPos local(BlockPos pos) {
        return pos.subtract(origin).rotate(back);
    }

    private static boolean within(BlockPos l, int x0, int y0, int z0, int x1, int y1, int z1) {
        return l.getX() >= x0 && l.getX() <= x1 && l.getY() >= y0 && l.getY() <= y1 && l.getZ() >= z0 && l.getZ() <= z1;
    }

    public boolean near(BlockPos pos, int margin) {
        BlockPos a = site.min, b = site.max;
        return within(local(pos), a.getX() - margin, a.getY() - margin, a.getZ() - margin, b.getX() + margin, b.getY() + margin, b.getZ() + margin);
    }

    public boolean owns(BlockPos remains) {
        for (BlockPos r : site.remains) if (at(r).equals(remains)) return true;
        return false;
    }

    private static boolean survivor(ServerPlayerEntity p) {
        return p.isAlive() && !p.isCreative() && !p.isSpectator();
    }

    private boolean haunted(ServerWorld w) {
        for (BlockPos r : site.remains) if (w.getBlockState(at(r)).getBlock() instanceof RemainsBlock) return true;
        return false;
    }

    public boolean truce(ServerWorld w) {
        if (site.house) return !locked;
        return site == Site.CEMETERY_3 && !SiteData.of(w).has(key, SiteData.SPRUNG);
    }

    // ---------- щотіку ----------
    /** false — поруч нікого, ділянка засинає. */
    boolean tick(ServerWorld w) {
        List<ServerPlayerEntity> players = new ArrayList<>();
        for (ServerPlayerEntity p : w.getPlayers()) if (!p.isSpectator() && near(p.getBlockPos(), 28)) players.add(p);
        if (players.isEmpty()) {
            if (locked) unlock(w, null);
            clearLabel();
            return false;
        }
        if (site.house) house(w, players);
        else cemetery(w, players);
        return true;
    }

    // ---------- кладовище ----------
    void ringBell() {
        if (site.house || bellRings > 0) return;
        bellRings = 4;
        bellWait = 0;
    }

    private void cemetery(ServerWorld w, List<ServerPlayerEntity> players) {
        if (bellRings > 0 && --bellWait <= 0) {
            bellRings--;
            bellWait = 16;
            BlockPos bell = at(site.bell);
            if (w.getBlockState(bell).getBlock() instanceof BellBlock b) b.ring(w, bell, turn.rotate(Direction.SOUTH));
        }
        if (w.getTime() % 10 == 0) engrave(w, players);
        if (site == Site.CEMETERY_3) trap(w, players);
    }

    /** На порожній відкритій могилі з'являється ім'я того, хто до неї підійшов. */
    private void engrave(ServerWorld w, List<ServerPlayerEntity> players) {
        BlockPos stone = at(site.openGrave);
        Vec3d middle = Vec3d.ofCenter(stone);
        if (!labelsCleaned) { // напис, що лишився від минулого запуску
            labelsCleaned = true;
            for (Entity old : w.getEntitiesByClass(Entity.class, new Box(stone).expand(1.0), e -> e.getCommandTags().contains(NAME_TAG))) old.discard();
        }
        ServerPlayerEntity who = null;
        double best = 9 * 9;
        for (ServerPlayerEntity p : players) {
            double d = p.squaredDistanceTo(middle);
            if (d < best) {
                best = d;
                who = p;
            }
        }
        if (who == null || w.getBlockState(stone).isAir()) {
            clearLabel();
            return;
        }
        String name = who.getGameProfile().getName();
        if (label != null && !label.isRemoved() && name.equals(labelName)) return;
        clearLabel();
        Entity text = EntityType.TEXT_DISPLAY.create(w);
        if (text == null) return;
        try {
            text.readNbt(StringNbtReader.parse("{billboard:\"fixed\",alignment:\"center\",background:0,line_width:400,view_range:0.4f,"
                    + "transformation:{translation:[0f,0f,0f],left_rotation:[0f,0f,0f,1f],scale:[0.27f,0.27f,0.27f],right_rotation:[0f,0f,0f,1f]},"
                    + "text:'{\"translate\":\"site.supernatural.rest\",\"with\":[\"" + name.replaceAll("[^A-Za-z0-9_]", "_") + "\"],\"color\":\"#2A2A2E\"}'}"));
        } catch (Exception e) {
            return;
        }
        Direction front = turn.rotate(Direction.SOUTH);
        text.refreshPositionAndAngles(middle.x + front.getOffsetX() * 0.2, stone.getY() + 0.47, middle.z + front.getOffsetZ() * 0.2, front.asRotation(), 0);
        text.addCommandTag(NAME_TAG);
        w.spawnEntity(text);
        label = text;
        labelName = name;
        GhostSounds.one(w, middle.x, middle.y, middle.z, "block.grindstone.use", 0.5f, 0.5f);
        w.spawnParticles(ParticleTypes.ASH, middle.x, middle.y, middle.z, 12, 0.3, 0.3, 0.3, 0.01);
    }

    private void clearLabel() {
        if (label != null) label.discard();
        label = null;
        labelName = "";
    }

    /** Хто побував у склепі, на виході провалюється в яму, і прокидаються всі привиди. */
    private void trap(ServerWorld w, List<ServerPlayerEntity> players) {
        SiteData data = SiteData.of(w);
        if (data.has(key, SiteData.SPRUNG)) return;
        for (ServerPlayerEntity p : players) {
            if (!survivor(p)) continue;
            BlockPos l = local(p.getBlockPos());
            if (within(l, Site.PIT_X - 1, 0, 2, Site.PIT_X + 1, 4, 3)) {
                if (!data.has(key, SiteData.VISITED)) data.mark(key, SiteData.VISITED);
            } else if (data.has(key, SiteData.VISITED) && within(l, Site.PIT_X - 1, 0, Site.PIT_Z - 1, Site.PIT_X + 1, 3, Site.PIT_Z + 1) && haunted(w)) {
                data.mark(key, SiteData.SPRUNG);
                collapse(w);
                for (BlockPos r : site.remains) Sites.rouse(w, at(r), p);
                ringBell();
                return;
            }
        }
    }

    private void collapse(ServerWorld w) {
        for (int y = 1; y >= -Site.PIT_DEPTH; y--) {
            for (int x = Site.PIT_X - 1; x <= Site.PIT_X + 1; x++) {
                for (int z = Site.PIT_Z - 1; z <= Site.PIT_Z + 1; z++) {
                    BlockPos b = at(x, y, z);
                    BlockState s = w.getBlockState(b);
                    if (s.isAir() || w.getBlockEntity(b) != null) continue;
                    if (y >= -1) w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.05);
                    w.setBlockState(b, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                }
            }
        }
        int floor = -Site.PIT_DEPTH;
        w.setBlockState(at(Site.PIT_X, floor - 1, Site.PIT_Z), Blocks.BONE_BLOCK.getDefaultState(), Block.NOTIFY_ALL);
        w.setBlockState(at(Site.PIT_X + 1, floor, Site.PIT_Z - 1), Blocks.SKELETON_SKULL.getDefaultState(), Block.NOTIFY_ALL);
        w.setBlockState(at(Site.PIT_X - 1, floor, Site.PIT_Z + 1), Blocks.CANDLE.getDefaultState().with(Properties.LIT, true), Block.NOTIFY_ALL);
        BlockPos c = at(Site.PIT_X, 0, Site.PIT_Z);
        GhostSounds.one(w, c.getX() + 0.5, c.getY(), c.getZ() + 0.5, "entity.generic.explode", 0.9f, 0.6f);
        GhostSounds.one(w, c.getX() + 0.5, c.getY(), c.getZ() + 0.5, "block.rooted_dirt.break", 2.0f, 0.5f);
        GhostSounds.one(w, c.getX() + 0.5, c.getY(), c.getZ() + 0.5, "block.gravel.break", 2.0f, 0.6f);
    }

    // ---------- будинок ----------
    private void house(ServerWorld w, List<ServerPlayerEntity> players) {
        boolean haunted = haunted(w);
        if (haunted) {
            music(w, players);
            slam(w, players);
        }
        List<ServerPlayerEntity> inside = new ArrayList<>();
        boolean down = false;
        for (ServerPlayerEntity p : players) {
            BlockPos l = local(p.getBlockPos());
            if (!survivor(p) || !within(l, 1, -4, 1, site.walls.getX() - 1, -1, site.walls.getZ() - 1)) continue;
            inside.add(p);
            down |= l.getY() <= -3;
        }
        if (locked) {
            if (!haunted || inside.isEmpty()) unlock(w, haunted ? null : inside);
            else guard(w, inside);
        } else if (haunted && down) {
            lock(w, inside);
        }
    }

    /** Нотний блок грає сам: що ближче гравець до останків, то швидше й гучніше. */
    private void music(ServerWorld w, List<ServerPlayerEntity> players) {
        if (--noteWait > 0) return;
        BlockPos box = at(site.music);
        if (!(w.getBlockState(box).getBlock() instanceof NoteBlock)) {
            noteWait = 40;
            return;
        }
        double dist = 32;
        Vec3d grave = Vec3d.ofCenter(at(site.remains[0]));
        for (ServerPlayerEntity p : players) dist = Math.min(dist, Math.sqrt(p.squaredDistanceTo(grave)));
        double close = 1 - Math.max(0, Math.min(1, (dist - 3) / 25)); // 0 — далеко, 1 — біля останків
        noteWait = (int) Math.round(18 - 14 * close);
        int tone = TUNE[note++ % TUNE.length];
        if (tone == -99) return;
        Vec3d c = Vec3d.ofCenter(box);
        GhostSounds.one(w, c.x, c.y, c.z, "block.note_block.chime", (float) (0.35 + 1.4 * close), (float) (0.75 * Math.pow(2, tone / 12.0)));
        w.spawnParticles(ParticleTypes.NOTE, c.x, c.y + 0.7, c.z, 0, tone / 24.0 + 0.3, 0, 0, 1);
    }

    /** Перший, хто зайшов: двері грюкають за спиною, свічки гаснуть. Двері можна відчинити як завжди. */
    private void slam(ServerWorld w, List<ServerPlayerEntity> players) {
        SiteData data = SiteData.of(w);
        if (data.has(key, SiteData.SLAMMED)) return;
        boolean entered = false;
        for (ServerPlayerEntity p : players) entered |= within(local(p.getBlockPos()), 1, 1, 1, site.walls.getX() - 1, 4, site.walls.getZ() - 1);
        if (!entered) return;
        data.mark(key, SiteData.SLAMMED);
        BlockPos door = at(site.door);
        BlockState st = w.getBlockState(door);
        if (st.getBlock() instanceof DoorBlock d) d.setOpen(null, w, st, door, false);
        GhostSounds.one(w, door.getX() + 0.5, door.getY() + 1, door.getZ() + 0.5, "entity.zombie.attack_wooden_door", 1.2f, 0.6f);
        for (int x = site.min.getX(); x <= site.max.getX(); x++) {
            for (int y = 1; y <= site.max.getY(); y++) {
                for (int z = site.min.getZ(); z <= site.max.getZ(); z++) {
                    BlockPos b = at(x, y, z);
                    BlockState s = w.getBlockState(b);
                    if (s.getBlock() instanceof AbstractCandleBlock && s.get(Properties.LIT)) AbstractCandleBlock.extinguish(null, s, w, b);
                }
            }
        }
    }

    // ---------- замкнений підвал ----------
    /** Стіни, стеля (підлога будинку), дно підвалу, а також драбина: усе це не зламати, доки люк замкнено. */
    private boolean inShell(BlockPos l) {
        if (!within(l, 0, -5, 0, site.walls.getX(), 0, site.walls.getZ())) return false;
        boolean ladder = l.getX() == site.hatch.getX() && (l.getZ() == site.hatch.getZ() || l.getZ() == site.hatch.getZ() - 1);
        return ladder || !within(l, 1, -4, 1, site.walls.getX() - 1, -2, site.walls.getZ() - 1);
    }

    private void lock(ServerWorld w, List<ServerPlayerEntity> inside) {
        locked = true;
        lockAge = 0;
        swing(w, false);
        shell.clear();
        for (int x = 0; x <= site.walls.getX(); x++) {
            for (int y = -5; y <= 0; y++) {
                for (int z = 0; z <= site.walls.getZ(); z++) {
                    BlockPos l = new BlockPos(x, y, z);
                    if (inShell(l)) shell.put(at(l), w.getBlockState(at(l)));
                }
            }
        }
        supplies(w, inside);
        Sites.rouse(w, at(site.remains[0]), inside.get(0));
        for (ServerPlayerEntity p : inside) p.sendMessage(Text.translatable("message.supernatural.cellar.locked"), true);
    }

    private void guard(ServerWorld w, List<ServerPlayerEntity> inside) {
        lockAge++;
        if (lockAge % 4 == 0) {
            shell.forEach((pos, state) -> {
                if (!w.getBlockState(pos).equals(state)) w.setBlockState(pos, state, Block.NOTIFY_LISTENERS);
            });
        }
        if (lockAge % 20 == 0) Sites.rouse(w, at(site.remains[0]), inside.get(w.random.nextInt(inside.size())));
        if (lockAge % 100 == 0) supplies(w, inside);
    }

    /** won — хто був у підвалі, коли привида здолали. */
    private void unlock(ServerWorld w, @Nullable List<ServerPlayerEntity> won) {
        locked = false;
        shell.clear();
        swing(w, true);
        if (won != null) for (ServerPlayerEntity p : won) p.sendMessage(Text.translatable("message.supernatural.cellar.open"), true);
    }

    private void swing(ServerWorld w, boolean open) {
        BlockPos hatch = at(site.hatch);
        BlockState st = w.getBlockState(hatch);
        if (st.contains(Properties.OPEN)) w.setBlockState(hatch, st.with(Properties.OPEN, open), Block.NOTIFY_LISTENERS);
        double x = hatch.getX() + 0.5, y = hatch.getY(), z = hatch.getZ() + 0.5;
        GhostSounds.one(w, x, y, z, open ? "block.wooden_trapdoor.open" : "block.wooden_trapdoor.close", 1.4f, 0.6f);
        GhostSounds.one(w, x, y, z, open ? "block.chain.break" : "block.chain.place", 1.4f, 0.6f);
    }

    /** Щоб ніхто не застряг назавжди: у підвалі завжди вистачає солі й є кресало. */
    private void supplies(ServerWorld w, List<ServerPlayerEntity> inside) {
        BlockState remains = w.getBlockState(at(site.remains[0]));
        BlockPos barrel = at(site.barrel);
        Inventory box = w.getBlockEntity(barrel) instanceof Inventory i ? i : null;
        int salt = remains.contains(RemainsBlock.SALT) ? remains.get(RemainsBlock.SALT) : SALT;
        int steel = 0;
        if (box != null) {
            box.getStack(0); // лише тепер гра наповнює бочку з таблиці
            salt += box.count(ModItems.SALT);
            steel += box.count(Items.FLINT_AND_STEEL);
        }
        for (ServerPlayerEntity p : inside) {
            salt += p.getInventory().count(ModItems.SALT);
            steel += p.getInventory().count(Items.FLINT_AND_STEEL);
        }
        if (salt < SALT) give(w, box, barrel, ModItems.SALT, SALT - salt);
        if (steel == 0) give(w, box, barrel, Items.FLINT_AND_STEEL, 1);
    }

    private static void give(ServerWorld w, @Nullable Inventory box, BlockPos barrel, Item item, int count) {
        ItemStack stack = new ItemStack(item, count);
        for (int i = 0; box != null && i < box.size(); i++) {
            if (box.getStack(i).isEmpty()) {
                box.setStack(i, stack);
                box.markDirty();
                return;
            }
        }
        ItemScatterer.spawn(w, barrel.getX() + 0.5, barrel.getY() + 0.5, barrel.getZ() + 0.5, stack);
    }

    boolean guarded(ServerWorld w, BlockPos pos) {
        if (!site.house) return false;
        if (at(site.chest).equals(pos)) return haunted(w);
        return locked && shell.containsKey(pos);
    }

    void explain(PlayerEntity p, BlockPos pos) {
        p.sendMessage(Text.translatable("message.supernatural.cellar." + (at(site.chest).equals(pos) ? "chest" : "locked")), true);
    }
}