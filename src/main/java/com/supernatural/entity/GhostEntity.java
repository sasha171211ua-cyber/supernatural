package com.supernatural.entity;

import com.supernatural.block.ModBlocks;
import com.supernatural.ghost.GhostType;
import com.supernatural.grave.GraveManager;
import com.supernatural.item.PokerItem;
import com.supernatural.site.Sites;
import com.supernatural.util.LightEffects;
import com.supernatural.util.SaltBarrier;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.stat.Stats;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Привид. Один зареєстрований тип сутності, шість видів (GhostType) через синхронізоване поле.
 * Сервер — джерело істини для стану; клієнт лише малює.
 */
public class GhostEntity extends HostileEntity {
    private static final TrackedData<Integer> TYPE =
            DataTracker.registerData(GhostEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private static final TrackedData<Integer> ANIM =
            DataTracker.registerData(GhostEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final byte STATUS_HURT = 100, STATUS_TELEPORT = 101;

    /** Лише для клієнта: плавні переходи між позами. */
    public final GhostAnim anim = new GhostAnim();
    private int appearTicks;

    public enum Mode { IDLE, CHASE, RETREAT, WAIT, RETURN, DYING }

    private Mode mode = Mode.IDLE;
    private float hits; // примарна кочерга додає 1.5
    private int lastHit;
    private static final int CALM_HEAL = 600; // спокійний привид за 30 с забуває удари (револьвер перезаряджається 10 с)
    private int modeTimer;
    private int attackCd;
    // здібності за один бій (від початку погоні до відступу)
    private static final int ABILITIES_MIN = 4, ABILITIES_MAX = 7;
    private static final int CLONE_LIFE = 120; // 6 с
    private int abilityCd = 30;
    private int abilityUses;
    private int dashBack;
    private int dashTicks;
    // усі ворожі, крім Злого (у нього ривок — основна здібність), теж кидаються, але рідше
    private static final int EXTRA_DASHES = 3;
    private int extraDashes;
    private int extraDashCd = 100;
    // біля своєї могили привид сильніший
    private static final double GRAVE_POWER = 1.25, GRAVE_RANGE = 5;
    // відступ: світний слід 4–5 с, потім 1–3 с привида не видно
    private int trailTicks = 90;
    // погоня без успіху: гравець далеко або його не видно, і відстань не меншає
    private static final double LOST_RANGE = 60;
    private static final int LOST_FAR = 100, LOST_UNSEEN = 300;
    private int farTicks;
    private int unseenTicks;
    private double lastDist;
    private int clonePlan = 2;
    private int clonesUsed;
    private int cloneCd = 60;
    private UUID ownerId;
    private final Map<BlockPos, Long> lights = new HashMap<>(); // лампа → коли блимне наступного разу
    private int lightScanAge = -100;
    private static final int BLOW_CHARGE = 30, BLOW_COOLDOWN = 100;
    private int blowCharge;
    private int blowCd;
    // сольові кулі: частки удару накопичуються, а темп обмежений темпом кочерги (1 удар на 14 тіків, запас — 2 удари)
    private static final float SALT_BUDGET = 2.0f;
    private float saltPart;
    private float saltBudget = SALT_BUDGET;
    private int flickerCd = 80;
    private int stuckCount;
    private double lastHomeDist = Double.MAX_VALUE;
    // удар кочергою рахується лише з повним відкатом (запас — 1 тік на затримку мережі)
    private static final float FULL_CHARGE = 0.95f;
    private UUID chargedBy;
    private long chargedAt = -1;
    private boolean hasGrave;
    private boolean illusion;
    private boolean registered;
    private int illusionLife;
    private long graveKey;
    private BlockPos homePos = BlockPos.ORIGIN;
    private BlockPos restPos = BlockPos.ORIGIN;
    private UUID targetId;
    private int targetDeaths; // скільки разів ціль помирала на початок погоні
    // кого привид уже вбив (false — ще не відходив від могили, true — відійшов): їх не чіпає, доки не підійдуть знову
    private static final double SPARED_LEAVE = 16, SPARED_RETURN = 8;
    private final Map<UUID, Boolean> spared = new HashMap<>();
    private UUID rewardTo;

    public GhostEntity(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
        setPersistent();
        setNoGravity(true);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(TYPE, 0);
        builder.add(ANIM, 0);
    }

    public GhostType getGhostType() {
        return GhostType.byOrdinal(dataTracker.get(TYPE));
    }

    public void setGhostType(GhostType t) {
        dataTracker.set(TYPE, t.ordinal());
        if (getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH) != null) {
            getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(t.health);
        }
        setHealth((float) t.health);
    }

    public void bindGrave(long key, BlockPos remains, BlockPos rest) {
        this.hasGrave = true;
        this.graveKey = key;
        this.homePos = remains;
        this.restPos = rest;
    }

    public void makeIllusion(int life, UUID owner, UUID target) {
        this.illusion = true;
        this.illusionLife = life;
        this.ownerId = owner;
        this.targetId = target;
        this.mode = Mode.CHASE;
        this.attackCd = 15;
        appear();
    }

    /** Піднімається із землі. */
    public void appear() {
        appearTicks = GhostAnim.APPEAR_TICKS;
        dataTracker.set(ANIM, GhostAnim.State.APPEAR.ordinal());
    }

    public boolean isIllusion() {
        return illusion;
    }

    /** Новий бій: скидає лічильники здібностей. */
    private void startFight() {
        mode = Mode.CHASE;
        saltPart = 0;
        abilityUses = 0;
        abilityCd = 25 + random.nextInt(20);
        dashBack = 0;
        dashTicks = 0;
        extraDashes = 0;
        extraDashCd = 60 + random.nextInt(60);
        farTicks = 0;
        unseenTicks = 0;
        lastDist = Double.MAX_VALUE;
        clonesUsed = 0;
        clonePlan = 1 + random.nextInt(3); // 1–3
        cloneCd = 60 + random.nextInt(60);
    }

    @Nullable
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason,
                                 @Nullable EntityData entityData) {
        if (spawnReason == SpawnReason.SPAWN_EGG) {
            setGhostType(GhostType.byOrdinal(random.nextInt(GhostType.values().length)));
        }
        homePos = getBlockPos();
        restPos = getBlockPos();
        appear();
        return super.initialize(world, difficulty, spawnReason, entityData);
    }

    // ---------- збереження ----------
    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("GhostType", getGhostType().ordinal());
        nbt.putFloat("Hits", hits);
        nbt.putString("Mode", mode.name());
        nbt.putInt("Timer", modeTimer);
        nbt.putBoolean("HasGrave", hasGrave);
        nbt.putLong("GraveKey", graveKey);
        nbt.putLong("Home", homePos.asLong());
        nbt.putLong("Rest", restPos.asLong());
        nbt.putBoolean("Illusion", illusion);
        nbt.putInt("IllusionLife", illusionLife);
        if (targetId != null) nbt.putUuid("Target", targetId);
        nbt.putInt("TargetDeaths", targetDeaths);
        NbtList sp = new NbtList();
        for (Map.Entry<UUID, Boolean> e : spared.entrySet()) {
            NbtCompound c = new NbtCompound();
            c.putUuid("id", e.getKey());
            c.putBoolean("left", e.getValue());
            sp.add(c);
        }
        nbt.put("Spared", sp);
        if (rewardTo != null) nbt.putUuid("RewardTo", rewardTo);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("GhostType")) setGhostType(GhostType.byOrdinal(nbt.getInt("GhostType")));
        else if (nbt.contains("Type")) setGhostType(GhostType.byId(nbt.getString("Type")));
        hits = nbt.getFloat("Hits");
        try {
            mode = Mode.valueOf(nbt.getString("Mode"));
        } catch (IllegalArgumentException e) {
            mode = Mode.IDLE;
        }
        modeTimer = nbt.getInt("Timer");
        hasGrave = nbt.getBoolean("HasGrave");
        graveKey = nbt.getLong("GraveKey");
        if (nbt.contains("Home")) homePos = BlockPos.fromLong(nbt.getLong("Home"));
        if (nbt.contains("Rest")) restPos = BlockPos.fromLong(nbt.getLong("Rest"));
        illusion = nbt.getBoolean("Illusion");
        illusionLife = nbt.getInt("IllusionLife");
        if (nbt.containsUuid("Target")) targetId = nbt.getUuid("Target");
        if (nbt.contains("TargetDeaths")) targetDeaths = nbt.getInt("TargetDeaths");
        else targetId = null; // збережено старою версією: ціль обирається наново
        spared.clear();
        NbtList sp = nbt.getList("Spared", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < sp.size(); i++) spared.put(sp.getCompound(i).getUuid("id"), sp.getCompound(i).getBoolean("left"));
        if (nbt.containsUuid("RewardTo")) rewardTo = nbt.getUuid("RewardTo");
    }

    // ---------- звуки / налаштування ----------
    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return null; // свої голоси: GhostSounds
    }

    @Override
    public int getMinAmbientSoundDelay() {
        return 140;
    }

    @Override
    public void playAmbientSound() {
        if (getWorld().isClient || mode == Mode.WAIT || mode == Mode.DYING) return;
        voice(GhostSounds.Cue.IDLE, 1.0f);
    }

    private void voice(GhostSounds.Cue cue, float volume) {
        GhostSounds.play(getWorld(), getX(), getY() + 1, getZ(), getGhostType(), cue, volume);
    }

    /** Після відступу привид на 1–3 с зникає повністю. */
    @Override
    public boolean isInvisible() {
        return super.isInvisible() || dataTracker.get(ANIM) == GhostAnim.State.HIDDEN.ordinal();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_VEX_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_VEX_DEATH;
    }

    @Override
    protected boolean isDisallowedInPeaceful() {
        return false;
    }

    // ---------- шкода: лише кочерги й сольові набої ----------
    /** Перед кожним ударом гравця: чи заповнився відкат зброї. */
    public void prepareHit(PlayerEntity p, float charge) {
        chargedBy = charge >= FULL_CHARGE ? p.getUuid() : null;
        chargedAt = getWorld().getTime();
    }
    @Override
    public boolean damage(DamageSource source, float amount) {
        if (getWorld().isClient) return false;
        if (source.isOf(DamageTypes.GENERIC_KILL) || source.isOf(DamageTypes.OUT_OF_WORLD)) {
            return super.damage(source, amount); // лише /kill та порожнеча
        }
        if (!(source.getAttacker() instanceof ServerPlayerEntity p)
                || source.getSource() != p
                || !(p.getMainHandStack().getItem() instanceof PokerItem poker)) {
            return false;
        }
        if (mode == Mode.DYING) return false;
        ServerWorld sw = (ServerWorld) getWorld();
        boolean charged = p.getUuid().equals(chargedBy) && chargedAt == sw.getTime();
        chargedBy = null;
        GhostType t = getGhostType();
        if (illusion) { // клон зникає, лічильник не рахується
            if (!charged) return false;
            dispel(sw);
            return true;
        }
        provoke(p);
        if (!charged || !vulnerable(t, p)) return false;
        countHit(sw, t, p, poker.power);
        return true;
    }

    /** Удар по спокійному привиду починає бій, навіть якщо він уже відпустив цього гравця. */
    private void provoke(ServerPlayerEntity p) {
        if (!getGhostType().hostile() || !huntable(p) || mode != Mode.IDLE && mode != Mode.RETURN) return;
        engage(p);
    }

    /** Удари рахуються в бою, а від гравця у креативі, за яким привид не женеться, — і по спокійному привиду. */
    private boolean vulnerable(GhostType t, ServerPlayerEntity p) {
        return t.hostile() && (mode == Mode.CHASE || p.isCreative() && (mode == Mode.IDLE || mode == Mode.RETURN));
    }

    /** Постріл Кольта: клон зникає, справжній привид згорає там, де стоїть, разом з останками, надгробком і урною. */
    public void banish(ServerPlayerEntity p) {
        if (!(getWorld() instanceof ServerWorld sw) || isRemoved() || mode == Mode.DYING) return;
        if (illusion) {
            dispel(sw);
            return;
        }
        BlockPos grave = hasGrave ? BlockPos.fromLong(graveKey) : homePos;
        if (hasGrave) GraveManager.destroy(sw, grave);
        startDying(sw, p, grave);
    }

    private void engage(ServerPlayerEntity p) {
        spared.remove(p.getUuid());
        targetId = p.getUuid();
        targetDeaths = deaths(p);
        startFight();
        attackCd = 20;
        voice(GhostSounds.Cue.START, 1.0f);
        if (hasGrave && getWorld() instanceof ServerWorld sw) Sites.onWake(sw, BlockPos.fromLong(graveKey));
    }

    /** Пастка кладовища чи будинку: спокійний привид одразу кидається на гравця. */
    public void wake(ServerPlayerEntity p) {
        if (!illusion) provoke(p);
    }

    /** Полює лише на живих гравців у виживанні чи пригоді. */
    private static boolean huntable(ServerPlayerEntity p) {
        return p.isAlive() && !p.isCreative() && !p.isSpectator();
    }

    private static int deaths(ServerPlayerEntity p) {
        return p.getStatHandler().getStat(Stats.CUSTOM.getOrCreateStat(Stats.DEATHS));
    }

    /** Ціль загинула (навіть якщо вже відродилася): привид відпускає її. */
    private void checkTargetDeath(ServerWorld sw) {
        if (targetId == null) return;
        ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(targetId);
        if (p == null || p.isAlive() && deaths(p) == targetDeaths) return;
        spared.put(targetId, false);
        targetId = null;
    }

    /** Відпущений гравець знову стає ціллю, лише коли відійде від могили й сам повернеться до неї. */
    private boolean isSpared(ServerPlayerEntity p) {
        Boolean left = spared.get(p.getUuid());
        if (left == null) return false;
        double d = Math.sqrt(p.squaredDistanceTo(Vec3d.ofCenter(homePos)));
        if (!left) {
            if (d > SPARED_LEAVE) spared.put(p.getUuid(), true);
            return true;
        }
        if (d > SPARED_RETURN) return true;
        spared.remove(p.getUuid());
        return false;
    }

    private void dispel(ServerWorld sw) {
        sw.spawnParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 12, 0.3, 0.5, 0.3, 0.02);
        discard();
    }

    /** Постріл сольовим набоєм. power — скільком ударам кочергою він дорівнює. */
    public void saltHit(ServerPlayerEntity p, float power) {
        if (!(getWorld() instanceof ServerWorld sw) || isRemoved()) return;
        GhostType t = getGhostType();
        if (illusion) {
            dispel(sw);
            return;
        }
        provoke(p);
        if (!vulnerable(t, p)) return;
        float part = Math.min(power, saltBudget);
        saltBudget -= part;
        saltPart += part;
        while (saltPart >= 0.99f && vulnerable(t, p)) {
            saltPart -= 1.0f;
            countHit(sw, t, p, 1);
        }
        saltPart = Math.max(0, saltPart);
    }

    /** Зарахований удар кочергою або сіллю; power — скільком ударам залізної кочерги він дорівнює. */
    private void countHit(ServerWorld sw, GhostType t, ServerPlayerEntity p, float power) {
        hits += power;
        lastHit = age;
        // короткий бій: здібності встигають спрацювати щонайменше ABILITIES_MIN разів до відступу
        int need = (int) Math.round(t.hitsToRetreat * power());
        if (abilityUses < (int) (ABILITIES_MIN * (hits + power) / need)) abilityCd = Math.min(abilityCd, 4);
        if (t == GhostType.ANCIENT && clonesUsed == 0 && hits >= 3) cloneCd = 0;
        takeKnockback(0.15, p.getX() - getX(), p.getZ() - getZ());
        setHealth(Math.max(1.0f, getMaxHealth() * (1.0f - hits / need)));
        sw.sendEntityStatus(this, STATUS_HURT);
        voice(GhostSounds.Cue.HURT, 1.0f);
        if (hits >= need) {
            mode = Mode.RETREAT;
            modeTimer = 0;
            trailTicks = 80 + random.nextInt(21);
            lastHomeDist = Double.MAX_VALUE;
            stuckCount = 0;
            setAttacking(false);
        }
    }

    // ---------- бар'єр солі ----------
    @Override
    public void move(MovementType type, Vec3d movement) {
        if (!getWorld().isClient && mode != Mode.DYING && movement.lengthSquared() > 1.0E-8) {
            Vec3d from = getPos();
            if (SaltBarrier.crosses(getWorld(), from, from.add(movement))) {
                Vec3d mx = new Vec3d(movement.x, movement.y, 0);
                Vec3d mz = new Vec3d(0, movement.y, movement.z);
                if (!SaltBarrier.crosses(getWorld(), from, from.add(mx))) {
                    movement = mx;
                } else if (!SaltBarrier.crosses(getWorld(), from, from.add(mz))) {
                    movement = mz;
                } else {
                    movement = new Vec3d(0, movement.y, 0);
                    if (SaltBarrier.crosses(getWorld(), from, from.add(movement))) movement = Vec3d.ZERO;
                }
            }
        }
        super.move(type, movement);
    }

    // ---------- головний цикл ----------
    @Override
    public void tick() {
        if (!getWorld().isClient && getWorld() instanceof ServerWorld sw) {
            serverTick(sw);
            if (appearTicks > 0) appearTicks--;
            dataTracker.set(ANIM, animState().ordinal());
        } else {
            if (handSwinging && handSwingTicks < 0) anim.startSlash();
            anim.tick(GhostAnim.byId(dataTracker.get(ANIM)));
        }
        super.tick();
    }

    private GhostAnim.State animState() {
        if (mode == Mode.DYING) return GhostAnim.State.DYING;
        if (appearTicks > 0) return GhostAnim.State.APPEAR;
        if (mode == Mode.WAIT) return GhostAnim.State.HIDDEN;
        if (mode == Mode.RETREAT) return GhostAnim.State.RETREAT;
        if (mode != Mode.CHASE) return GhostAnim.State.IDLE;
        if (blowCharge > 0) return GhostAnim.State.BLOW;
        if (dashBack > 0) return GhostAnim.State.WINDUP;
        return dashTicks > 0 ? GhostAnim.State.DASH : GhostAnim.State.CHASE;
    }

    @Override
    public void handleStatus(byte status) {
        if (status == STATUS_HURT) {
            hurtTime = maxHurtTime = 10; // червоний спалах
            anim.startHurt();
        } else if (status == STATUS_TELEPORT) {
            anim.startTeleport();
        } else {
            super.handleStatus(status);
        }
    }

    private void serverTick(ServerWorld sw) {
        GhostType t = getGhostType();
        if (attackCd > 0) attackCd--;
        saltBudget = Math.min(SALT_BUDGET, saltBudget + 1.0f / 14);
        if (abilityCd > 0) abilityCd--;
        if (cloneCd > 0) cloneCd--;

        if (!registered) {
            registered = true;
            if (hasGrave && !GraveManager.claim(sw, graveKey, getUuid())) {
                discard(); // дублікат одного захоронення
                return;
            }
        }
        if (illusion) {
            cloneTick(sw, t);
            return;
        }
        if (hasGrave && age % 20 == 0) GraveManager.touch(sw, graveKey, getUuid());

        checkTargetDeath(sw);
        if (mode != Mode.WAIT) ambient(sw, t);
        if (mode != Mode.DYING && t.hostile()) lights(sw, t);
        switch (mode) {
            case IDLE -> idle(sw, t);
            case CHASE -> chase(sw, t);
            case RETREAT -> retreat(sw);
            case RETURN -> {
                if (flyHome(0.3)) mode = Mode.IDLE;
            }
            case WAIT -> {
                noClip = true;
                setVelocity(Vec3d.ZERO);
                if (--modeTimer <= 0) resume(sw);
            }
            case DYING -> dying(sw, t);
        }
    }

    /** Лампи навколо привида й гравця мерехтять увесь бій (і під час відступу), кожна у власному ритмі, аж до перемоги. */
    private void lights(ServerWorld sw, GhostType t) {
        ServerPlayerEntity p = mode == Mode.IDLE || mode == Mode.RETURN ? null : targetPlayer(sw);
        if (p == null) { // спокійний привид: зрідка блимне одна лампа
            lights.clear();
            lightScanAge = -100;
            if (--flickerCd > 0) return;
            flickerCd = 10 * (t.flickerMinSec + random.nextInt(t.flickerMaxSec - t.flickerMinSec + 1));
            if (sw.getClosestPlayer(this, 48.0) != null) LightEffects.run(sw, this, t, false);
            return;
        }
        if (age - lightScanAge >= 40) {
            lightScanAge = age;
            LightEffects.track(sw, getBlockPos(), p.getBlockPos(), lights);
        }
        LightEffects.flicker(sw, lights, t);
    }
    private void ambient(ServerWorld sw, GhostType t) {
        if (age % 6 != 0) return;
        ParticleEffect p = switch (t) {
            case EVIL -> ParticleTypes.SMOKE;
            case ANCIENT -> ParticleTypes.ENCHANT;
            case CURSED -> ParticleTypes.SQUID_INK;
            case PEACEFUL -> ParticleTypes.END_ROD;
            default -> ParticleTypes.SOUL;
        };
        sw.spawnParticles(p, getX(), getY() + 1.0, getZ(), 1, 0.25, 0.5, 0.25, 0.01);
    }

    // ---------- стани ----------
    private void idle(ServerWorld sw, GhostType t) {
        setAttacking(false);
        noClip = !sw.isSpaceEmpty(this);
        Vec3d rest = Vec3d.ofCenter(restPos);
        Vec3d d = rest.subtract(getPos().add(0, getHeight() * 0.5, 0));
        double bob = Math.sin(age * 0.1) * 0.01;
        double sp = t == GhostType.PEACEFUL ? 0.04 : 0.05;
        if (d.length() > 1.5) setVelocity(d.normalize().multiply(sp).add(0, bob, 0));
        else setVelocity(new Vec3d(0, bob, 0));

        if (!t.hostile()) {
            peacefulHints(sw);
            return;
        }
        if (hits > 0 && age - lastHit > CALM_HEAL) heal();
        if (age % 10 == 0 && !(hasGrave && Sites.truce(sw, BlockPos.fromLong(graveKey)))) {
            PlayerEntity pl = sw.getClosestPlayer(getX(), getY(), getZ(), t.detect,
                    e -> e instanceof ServerPlayerEntity sp2 && huntable(sp2) && !isSpared(sp2));
            if (pl instanceof ServerPlayerEntity sp2) engage(sp2);
        }
    }

    private void peacefulHints(ServerWorld sw) {
        PlayerEntity pl = sw.getClosestPlayer(this, 24.0);
        if (pl == null || age % 30 != 0) return;
        Vec3d from = getPos().add(0, 1.0, 0);
        Vec3d to = Vec3d.ofCenter(homePos);
        for (int i = 1; i <= 6; i++) {
            Vec3d p = from.lerp(to, i / 6.0);
            sw.spawnParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
        }
        float yaw = (float) (MathHelper.atan2(pl.getZ() - getZ(), pl.getX() - getX()) * 57.29577951308232) - 90.0f;
        setYaw(yaw);
        setHeadYaw(yaw);
    }

    @Nullable
    private ServerPlayerEntity targetPlayer(ServerWorld sw) {
        if (targetId == null) return null;
        ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(targetId);
        if (p == null || !huntable(p) || p.getServerWorld() != sw) return null;
        return p;
    }

    private void chase(ServerWorld sw, GhostType t) {
        ServerPlayerEntity p = targetPlayer(sw);
        if (p == null) { // гравець загинув / пішов / у креативі / інший вимір
            targetId = null;
            setAttacking(false);
            mode = Mode.RETURN;
            return;
        }
        if (lostTrack(p)) { // гравець утік: привид вертається до могили й чекає там
            spared.put(targetId, true);
            targetId = null;
            heal();
            setAttacking(false);
            mode = Mode.RETURN;
            return;
        }
        double power = power();
        pursue(p, t.speed * power);
        if (t == GhostType.ANCIENT && blowSalt(sw, p)) return;
        tryHit(sw, t, p, (float) (t.damage * power));
        abilities(sw, t, p);
    }

    /** Гравець далі 60 блоків 5 с або 15 с поза видимістю, і привид до нього не наближається. */
    private boolean lostTrack(ServerPlayerEntity p) {
        double dist = distanceToTarget(p);
        boolean closing = dist < lastDist - 0.02;
        lastDist = dist;
        if (dist <= LOST_RANGE) farTicks = 0;
        else if (!closing) farTicks++;
        if (canSee(p)) unseenTicks = 0;
        else if (!closing) unseenTicks++;
        return farTicks >= LOST_FAR || unseenTicks >= LOST_UNSEEN;
    }

    /** До 5 блоків від своєї могили (надгробка чи останків) усі показники на чверть вищі. */
    private double power() {
        if (!hasGrave) return 1;
        double d = Math.min(getPos().distanceTo(Vec3d.ofCenter(homePos)), getPos().distanceTo(Vec3d.ofCenter(restPos)));
        return d <= GRAVE_RANGE ? GRAVE_POWER : 1;
    }

    private double distanceToTarget(ServerPlayerEntity p) {
        return p.getPos().add(0, p.getHeight() * 0.5, 0).distanceTo(getPos().add(0, getHeight() * 0.5, 0));
    }

    /**
     * Рух до гравця. Привид летить крізь стіни (сіль зупиняє його в move()), але завжди вирівнюється
     * по висоті ніг гравця: інакше він застрягав у підлозі й переставав бити.
     */
    private void pursue(ServerPlayerEntity p, double speed) {
        noClip = true;
        Vec3d d = p.getPos().subtract(getPos());
        double h = Math.sqrt(d.x * d.x + d.z * d.z);
        double dy = d.y + 0.03;
        Vec3d dir = h > 1.0E-3 ? new Vec3d(d.x / h, 0, d.z / h) : Vec3d.ZERO;
        Vec3d v;
        if (dashBack > 0) { // замах: відскок назад перед ривком
            v = dir.multiply(-0.35).add(0, MathHelper.clamp(dy, -speed, speed), 0);
            if (--dashBack == 0) dashTicks = 20;
        } else {
            if (dashTicks > 0) {
                dashTicks--;
                speed *= 2.4;
                if (h < 1.6) dashTicks = 0;
            }
            double stand = canSee(p) ? 1.2 : 0.3; // не видно гравця: виходимо зі стіни впритул
            v = dir.multiply(Math.max(0, h - stand)).add(0, dy, 0);
            double len = v.length();
            if (len > speed) v = v.multiply(speed / len);
        }
        setVelocity(v);
        face(d);
        setAttacking(h < 8);
    }

    private void tryHit(ServerWorld sw, GhostType t, ServerPlayerEntity p, float damage) {
        if (attackCd > 0 || dashBack > 0 || distanceToTarget(p) >= 2.4 || !canSee(p)) return;
        if (SaltBarrier.between(sw, getPos(), p.getPos()) != null) return; // сіль захищає і від удару
        p.damage(sw.getDamageSources().mobAttack(this), damage);
        swingHand(Hand.MAIN_HAND);
        voice(GhostSounds.Cue.ATTACK, 1.0f);
        attackCd = illusion ? t.attackCooldown : (int) Math.round(t.attackCooldown / power());
    }

    // ---------- Давній здуває сіль ----------
    /** Якщо сіль перегороджує шлях: 1.5 с набирає подих (видно й чути), тоді здуває її в радіусі 1 блока. true = зараз зайнятий. */
    private boolean blowSalt(ServerWorld sw, ServerPlayerEntity p) {
        if (blowCd > 0) {
            blowCd--;
            return false;
        }
        BlockPos salt = SaltBarrier.between(sw, getPos(), p.getPos());
        if (salt == null || Vec3d.ofCenter(salt).distanceTo(getPos()) > 4) {
            blowCharge = 0;
            return false;
        }
        setVelocity(Vec3d.ZERO);
        if (blowCharge++ == 0) GhostSounds.one(sw, getX(), getY() + 1, getZ(), "entity.breeze.inhale", 1.2f, 0.6f);
        sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 1.3, getZ(), 2, 0.4, 0.3, 0.4, 0.01);
        if (blowCharge < BLOW_CHARGE) return true;
        blowCharge = 0;
        blowCd = BLOW_COOLDOWN;
        for (BlockPos b : BlockPos.iterate(salt.add(-1, -1, -1), salt.add(1, 1, 1))) {
            if (sw.getBlockState(b).isOf(ModBlocks.SALT_LINE)) {
                scatter(sw, b);
                sw.breakBlock(b, true); // сіль розлітається предметами: її можна підібрати
            }
        }
        playSound(SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1.2f, 0.7f);
        return true;
    }

    /** Крупинки летять від привида. */
    private void scatter(ServerWorld sw, BlockPos b) {
        ParticleEffect grain = new BlockStateParticleEffect(ParticleTypes.BLOCK, sw.getBlockState(b));
        Vec3d away = Vec3d.ofCenter(b).subtract(getPos());
        away = new Vec3d(away.x, 0, away.z).normalize();
        for (int i = 0; i < 14; i++) {
            double x = b.getX() + random.nextDouble(), z = b.getZ() + random.nextDouble();
            double side = (random.nextDouble() - 0.5) * 0.6;
            sw.spawnParticles(i % 5 == 0 ? ParticleTypes.CLOUD : grain, x, b.getY() + 0.1, z, 0,
                    away.x - away.z * side, 0.25 + random.nextDouble() * 0.35, away.z + away.x * side, i % 5 == 0 ? 0.25 : 0.7);
        }
    }

    // ---------- клон Давнього ----------
    private void cloneTick(ServerWorld sw, GhostType t) {
        ServerPlayerEntity p = targetPlayer(sw);
        boolean ownerFights = ownerId != null && sw.getEntity(ownerId) instanceof GhostEntity o && o.mode == Mode.CHASE;
        if (p == null || !ownerFights || --illusionLife <= 0) {
            sw.spawnParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 10, 0.3, 0.5, 0.3, 0.02);
            discard();
            return;
        }
        ambient(sw, t);
        pursue(p, t.speed);
        tryHit(sw, t, p, (float) t.damage * 0.5f);
    }
    private void face(Vec3d d) {
        float yaw = (float) (MathHelper.atan2(d.z, d.x) * 57.29577951308232) - 90.0f;
        setYaw(yaw);
        setHeadYaw(yaw);
        setBodyYaw(yaw);
    }

    /** Місце для появи: спершу лише вільне, а якщо тісно — можна й у стіні (привид з неї вийде), але не на солі. */
    private boolean canAppear(ServerWorld sw, BlockPos bp, boolean insideBlocks) {
        if (!insideBlocks) return safe(sw, bp);
        return sw.isChunkLoaded(bp) && !SaltBarrier.columnHasSalt(sw, bp.getX(), bp.getY(), bp.getZ());
    }

    private boolean safe(ServerWorld sw, BlockPos bp) {
        return sw.isChunkLoaded(bp)
                && sw.getBlockState(bp).getCollisionShape(sw, bp).isEmpty()
                && sw.getBlockState(bp.up()).getCollisionShape(sw, bp.up()).isEmpty()
                && !SaltBarrier.columnHasSalt(sw, bp.getX(), bp.getY(), bp.getZ());
    }

    /** Слід до могили: 4–5 с привид світиться крізь стіни, тоді зникає повністю на 1–3 с. */
    private void retreat(ServerWorld sw) {
        flyHome(0.5);
        modeTimer++;
        if (modeTimer < trailTicks - 6) addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 6, 0, false, false));
        sw.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.0, getZ(), 2, 0.1, 0.1, 0.1, 0.01);
        if (modeTimer < trailTicks) return;
        sw.spawnParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 14, 0.3, 0.5, 0.3, 0.02);
        setVelocity(Vec3d.ZERO);
        mode = Mode.WAIT;
        modeTimer = 20 + random.nextInt(41);
    }

    /** Летить до могили крізь стіни. true — уже на місці. */
    private boolean flyHome(double speed) {
        noClip = true;
        setAttacking(false);
        Vec3d dest = Vec3d.ofCenter(homePos);
        Vec3d d = dest.subtract(getPos().add(0, getHeight() * 0.5, 0));
        double dist = d.length();
        if (dist < 1.0) {
            setVelocity(Vec3d.ZERO);
            return true;
        }
        setVelocity(d.normalize().multiply(Math.min(speed, dist)));
        face(d);
        if (age % 20 == 0) { // захист від зависання (наприклад, сіль на шляху)
            if (lastHomeDist - dist < 0.5) stuckCount++; else stuckCount = 0;
            lastHomeDist = dist;
            if (stuckCount >= 3) {
                refreshPositionAndAngles(dest.x, dest.y - getHeight() * 0.5, dest.z, getYaw(), 0);
                stuckCount = 0;
            }
        }
        return false;
    }
    private void heal() {
        hits = 0;
        saltPart = 0;
        setHealth(getMaxHealth());
    }

    /** Після відступу: повертається до гравця, затримка 0.8 с перед атакою. */
    private void resume(ServerWorld sw) {
        ServerPlayerEntity p = targetPlayer(sw);
        if (p == null) {
            heal();
            mode = Mode.RETURN; // міг зникнути далеко від могили
            return;
        }
        for (int i = 0; i < 20; i++) {
            double ang = random.nextDouble() * Math.PI * 2;
            double r = 4 + random.nextDouble() * 3;
            Vec3d c = p.getPos().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            BlockPos bp = BlockPos.ofFloored(c.x, p.getY(), c.z);
            if (!canAppear(sw, bp, i >= 12)) continue;
            if (SaltBarrier.crosses(sw, p.getPos(), c)) continue; // не з'являтися за лінією солі
            refreshPositionAndAngles(c.x, bp.getY(), c.z, getYaw(), 0);
            sw.spawnParticles(ParticleTypes.SOUL, c.x, bp.getY() + 1, c.z, 15, 0.3, 0.6, 0.3, 0.02);
            sw.sendEntityStatus(this, STATUS_TELEPORT);
            hits = 0;
            setHealth(getMaxHealth());
            startFight();
            attackCd = 16; // 0.8 с
            return;
        }
        modeTimer = 20; // повторити спробу пізніше
    }

    // ---------- здібності ----------
    private void abilities(ServerWorld sw, GhostType t, ServerPlayerEntity p) {
        double dist = distanceToTarget(p);
        if (dist > 40) return;
        if (t == GhostType.ANCIENT && clonesUsed < clonePlan && cloneCd <= 0) {
            if (spawnIllusion(sw, p)) {
                clonesUsed++;
                cloneCd = 160 + random.nextInt(100);
            } else {
                cloneCd = 20;
            }
        }
        if (extraDashCd > 0) extraDashCd--;
        else if (t != GhostType.EVIL && extraDashes < EXTRA_DASHES) {
            boolean dashed = dashBack == 0 && dashTicks == 0 && dash(sw, p, dist);
            if (dashed) extraDashes++;
            extraDashCd = dashed ? 120 + random.nextInt(80) : 20;
            if (dashed) return;
        }
        if (abilityCd > 0 || abilityUses >= ABILITIES_MAX) return;
        boolean used = switch (t) {
            case EVIL -> dash(sw, p, dist);
            case STRONG, ANCIENT, CURSED -> teleport(sw, p);
            default -> false;
        };
        if (!used) {
            abilityCd = 20;
            return;
        }
        abilityUses++;
        abilityCd = 55 + abilityUses * 25 + random.nextInt(15); // що довший бій, то більше разів (до ABILITIES_MAX)
        if (t == GhostType.CURSED) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 20 + random.nextInt(21), 0, false, false));
            if (random.nextFloat() < 0.30f) {
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 20, 0, false, false));
                LightEffects.run(sw, this, t, true);
            }
        }
    }

    /** Ривок: здалеку одразу кидається, зблизька спершу відскакує. */
    private boolean dash(ServerWorld sw, ServerPlayerEntity p, double dist) {
        if (SaltBarrier.between(sw, getPos(), p.getPos()) != null) return false;
        if (dist > 5) dashTicks = 30;
        else dashBack = 8;
        attackCd = Math.min(attackCd, 6);
        sw.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 15, 0.3, 0.5, 0.3, 0.05);
        playSound(SoundEvents.ENTITY_VEX_CHARGE, 1.0f, 0.7f);
        return true;
    }

    /** Телепорт за спину; якщо там немає місця — з будь-якого боку гравця. */
    private boolean teleport(ServerWorld sw, ServerPlayerEntity p) {
        Vec3d look = p.getRotationVec(1.0f);
        double behind = look.x * look.x + look.z * look.z < 1.0E-4 ? 0 : Math.atan2(-look.z, -look.x);
        for (int i = 0; i < 28; i++) {
            double ang = i < 8 ? behind + (random.nextDouble() - 0.5) * 0.8 : random.nextDouble() * Math.PI * 2;
            double r = 2 + random.nextDouble() * 1.5;
            Vec3d c = p.getPos().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            BlockPos bp = BlockPos.ofFloored(c.x, p.getY(), c.z);
            if (!canAppear(sw, bp, i >= 20)) continue;
            if (SaltBarrier.crosses(sw, getPos(), c)) continue;
            sw.spawnParticles(ParticleTypes.PORTAL, getX(), getY() + 1, getZ(), 20, 0.3, 0.6, 0.3, 0.2);
            refreshPositionAndAngles(c.x, p.getY() + 0.03, c.z, getYaw(), 0);
            sw.sendEntityStatus(this, STATUS_TELEPORT);
            sw.spawnParticles(ParticleTypes.PORTAL, c.x, p.getY() + 1, c.z, 20, 0.3, 0.6, 0.3, 0.2);
            playSound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.6f, 0.6f);
            attackCd = Math.max(attackCd, 10); // пів секунди, щоб гравець устиг відреагувати
            return true;
        }
        return false;
    }

    private boolean spawnIllusion(ServerWorld sw, ServerPlayerEntity p) {
        for (int i = 0; i < 16; i++) {
            double ang = random.nextDouble() * Math.PI * 2;
            double r = 2.5 + random.nextDouble() * 2;
            Vec3d c = p.getPos().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            BlockPos bp = BlockPos.ofFloored(c.x, p.getY(), c.z);
            if (!canAppear(sw, bp, i >= 10)) continue;
            if (SaltBarrier.crosses(sw, getPos(), c) || SaltBarrier.crosses(sw, p.getPos(), c)) continue;
            GhostEntity g = ModEntities.GHOST.create(sw);
            if (g == null) return false;
            g.setGhostType(getGhostType());
            g.makeIllusion(CLONE_LIFE, getUuid(), p.getUuid());
            g.refreshPositionAndAngles(c.x, p.getY() + 0.03, c.z, getYaw(), 0);
            sw.spawnParticles(ParticleTypes.POOF, c.x, p.getY() + 1, c.z, 12, 0.3, 0.5, 0.3, 0.02);
            return sw.spawnEntity(g);
        }
        return false;
    }
    // ---------- остаточне знищення ----------
    private void startDying(ServerWorld sw, ServerPlayerEntity p, BlockPos remains) {
        homePos = remains;
        mode = Mode.DYING;
        modeTimer = 0;
        rewardTo = p.getUuid();
        LightEffects.restoreAll(sw); // перемога: лампи більше не блимають
        setAttacking(false);
        setVelocity(Vec3d.ZERO);
        noClip = true;
    }

    /** Останки спалено: привид з'являється перед гравцем і згорає. */
    public void beginDestruction(ServerPlayerEntity p, BlockPos remains) {
        if (getWorld() instanceof ServerWorld sw) startDying(sw, p, remains);
        Vec3d look = p.getRotationVec(1.0f);
        Vec3d flat = new Vec3d(look.x, 0, look.z);
        flat = flat.lengthSquared() < 1.0E-4 ? new Vec3d(0, 0, 1) : flat.normalize().multiply(2.5);
        refreshPositionAndAngles(p.getX() + flat.x, p.getY(), p.getZ() + flat.z, getYaw(), 0);
        face(new Vec3d(-flat.x, 0, -flat.z));

    }

    /** Крик, поки горить: голосний на початку (чутно за ~35 блоків), далі слабшає разом із вогнем. */
    private void scream(ServerWorld sw, GhostType t, int tick) {
        if (tick == 0) voice(GhostSounds.Cue.SCREAM, 2.2f);
        else if (tick == 30) voice(GhostSounds.Cue.SCREAM, 0.7f);
        else if (tick == 56) voice(GhostSounds.Cue.SCREAM, 0.3f);
        float fade = 1 - tick / (float) GhostAnim.DYING_TICKS;
        if (t.hostile() && tick % 20 == 5) GhostSounds.one(sw, getX(), getY() + 1, getZ(), "block.fire.ambient", 1.2f * fade, 0.8f);
        if (tick % 12 != 8) return;
        String crack = switch (t) {
            case STRONG -> "item.armor.equip_chain";
            case ANCIENT -> "block.bone_block.break";
            case CURSED -> "block.chain.break";
            default -> null;
        };
        if (crack != null) GhostSounds.one(sw, getX(), getY() + 1, getZ(), crack, 0.4f + 0.8f * fade, 0.6f + random.nextFloat() * 0.3f);
    }

    private void dying(ServerWorld sw, GhostType t) {
        noClip = true;
        setVelocity(Vec3d.ZERO);
        scream(sw, t, modeTimer++);
        ParticleEffect fx = !t.hostile() ? ParticleTypes.END_ROD : modeTimer % 4 == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME;
        if (modeTimer % 2 == 0) {
            double h = 0.2 + 1.9 * modeTimer / GhostAnim.DYING_TICKS; // вогники йдуть слідом за розсипанням, знизу вгору
            sw.spawnParticles(fx, getX(), getY() + h, getZ(), 5, 0.35, 0.2, 0.35, 0.03);
        }
        if (modeTimer >= GhostAnim.DYING_TICKS) { // ~4 с
            GhostSounds.one(sw, getX(), getY() + 1, getZ(), "block.fire.extinguish", 0.5f, 0.6f);
            GraveManager.grantRewards(sw, t, getPos());
            GraveManager.crumbleGrave(sw, homePos);
            discard();
        }
    }
}
