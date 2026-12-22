package com.supernatural.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Блок, що зникає: самого блока вже немає, а ця тимчасова сутність програє його анімацію й щезає. Не зберігається. */
public class CrumbleEntity extends Entity {
    /** Тривалість у тіках. Урна: тремтить і тріскається до BREAK, далі розсипається; SHATTER — лише друга частина. */
    public enum Kind {
        URN(50), SHATTER(24), REMAINS(60), TOMBSTONE(50);

        public final int life;

        Kind(int life) {
            this.life = life;
        }
    }

    public static final int BREAK = 26;
    private static final TrackedData<BlockState> STATE =
            DataTracker.registerData(CrumbleEntity.class, TrackedDataHandlerRegistry.BLOCK_STATE);
    private static final TrackedData<Integer> KIND =
            DataTracker.registerData(CrumbleEntity.class, TrackedDataHandlerRegistry.INTEGER);

    public CrumbleEntity(EntityType<? extends CrumbleEntity> type, World world) {
        super(type, world);
        noClip = true;
    }

    public static void spawn(ServerWorld world, BlockPos pos, BlockState state, Kind kind) {
        CrumbleEntity e = ModEntities.CRUMBLE.create(world);
        if (e == null) return;
        e.dataTracker.set(STATE, state);
        e.dataTracker.set(KIND, kind.ordinal());
        e.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        world.spawnEntity(e);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        builder.add(STATE, Blocks.AIR.getDefaultState());
        builder.add(KIND, 0);
    }

    public BlockState getState() {
        return dataTracker.get(STATE);
    }

    public Kind getKind() {
        return Kind.values()[Math.floorMod(dataTracker.get(KIND), Kind.values().length)];
    }

    @Override
    public void tick() {
        super.tick();
        Kind kind = getKind();
        if (getWorld() instanceof ServerWorld sw) {
            switch (kind) {
                case URN -> urn(sw, age);
                case SHATTER -> urn(sw, age + BREAK - 1);
                case REMAINS -> remains(sw);
                case TOMBSTONE -> tombstone(sw);
            }
            if (age >= kind.life) discard();
        }
    }

    private void urn(ServerWorld sw, int t) {
        if (t < BREAK) {
            if (t % 8 == 1) sound(sw, SoundEvents.BLOCK_DECORATED_POT_HIT, 0.7f, 0.8f + t * 0.02f);
            if (t > 11 && t % 3 == 0) puff(sw, dust(), 2, 0.4, 0.2, 0.02);
        } else if (t == BREAK) {
            sound(sw, SoundEvents.BLOCK_DECORATED_POT_SHATTER, 1.0f, 0.9f);
            puff(sw, dust(), 30, 0.3, 0.25, 0.15);
            puff(sw, ParticleTypes.POOF, 4, 0.3, 0.15, 0.02);
        } else if (t % 2 == 0) {
            puff(sw, ParticleTypes.WHITE_ASH, 6, 0.3, 0.3, 0.01);
        }
    }

    private void remains(ServerWorld sw) {
        if (age == 1) sound(sw, SoundEvents.ITEM_FIRECHARGE_USE, 0.8f, 0.7f);
        if (age % 14 == 6) sound(sw, SoundEvents.BLOCK_FIRE_AMBIENT, 1.0f, 0.9f);
        if (age < 44) {
            double h = 0.55 * (1 - age / 60.0);
            puff(sw, ParticleTypes.FLAME, 3, h, 0.28, 0.02);
            if (age % 3 == 0) puff(sw, ParticleTypes.SOUL_FIRE_FLAME, 2, h, 0.25, 0.02);
            if (age % 5 == 0) puff(sw, ParticleTypes.LARGE_SMOKE, 1, h + 0.3, 0.2, 0.01);
        }
        if (age > 20) puff(sw, ParticleTypes.ASH, 5, 0.3, 0.35, 0.01);
        if (age == 46) {
            sound(sw, SoundEvents.BLOCK_FIRE_EXTINGUISH, 0.5f, 0.8f);
            puff(sw, ParticleTypes.POOF, 5, 0.15, 0.3, 0.01);
        }
    }

    private void tombstone(ServerWorld sw) {
        if (age == 1 || age == 12) sound(sw, SoundEvents.BLOCK_STONE_BREAK, 0.8f, 0.6f + age * 0.01f);
        if (age == 22) sound(sw, SoundEvents.BLOCK_GRAVEL_BREAK, 1.0f, 0.7f);
        if (age % 3 == 0) puff(sw, dust(), age < 20 ? 3 : 10, age < 20 ? 0.6 : 0.3, 0.3, 0.05);
        if (age == 40) puff(sw, ParticleTypes.POOF, 6, 0.1, 0.35, 0.01);
    }

    private ParticleEffect dust() {
        return new BlockStateParticleEffect(ParticleTypes.BLOCK, getState());
    }

    private void puff(ServerWorld sw, ParticleEffect p, int count, double height, double spread, double speed) {
        sw.spawnParticles(p, getX(), getY() + height, getZ(), count, spread, spread * 0.5, spread, speed);
    }

    private void sound(ServerWorld sw, SoundEvent s, float volume, float pitch) {
        sw.playSound(null, getBlockPos(), s, SoundCategory.BLOCKS, volume, pitch);
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
    }
}