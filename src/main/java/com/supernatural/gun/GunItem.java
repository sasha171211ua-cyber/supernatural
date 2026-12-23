package com.supernatural.gun;

import com.supernatural.entity.GhostEntity;
import com.supernatural.entity.GhostSounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Вогнепальна зброя. ПКМ — постріл, R — перезарядка. Постріл — миттєвий промінь (hitscan) на сервері.
 * V — змінити тип набоїв (звичайні / сольові).
 * Кількість і тип набоїв у зброї зберігаються в компоненті CUSTOM_DATA.
 */
public class GunItem extends Item {
    public final GunType gun;

    public GunItem(GunType gun) {
        super(new Item.Settings().maxCount(1));
        this.gun = gun;
    }

    // ---------- дані зброї ----------
    public static int getAmmo(ItemStack s) {
        NbtCompound nbt = s.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt();
        if (!nbt.contains("Ammo") && s.getItem() instanceof GunItem g && !g.gun.needsAmmo()) return g.gun.capacity; // Кольт одразу заряджений
        return nbt.getInt("Ammo");
    }

    public static void setAmmo(ItemStack s, int n) {
        s.apply(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT, c -> c.apply(nbt -> nbt.putInt("Ammo", n)));
    }

    private static long getReloadEnd(ItemStack s) {
        return s.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt().getLong("ReloadEnd");
    }

    public static boolean isReloading(ItemStack s) {
        return getReloadEnd(s) > 0;
    }

    private static void setReloadEnd(ItemStack s, long t) {
        s.apply(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT, c -> c.apply(nbt -> nbt.putLong("ReloadEnd", t)));
    }

    /** Чи заряджена зброя сольовими набоями. */
    public static boolean isSalt(ItemStack s) {
        return s.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt().getBoolean("Salt");
    }

    private static void setSalt(ItemStack s, boolean salt) {
        s.apply(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT, c -> c.apply(nbt -> nbt.putBoolean("Salt", salt)));
    }

    private Item ammoItem(boolean salt) {
        return Registries.ITEM.get(Identifier.of("supernatural", gun.ammoId(salt)));
    }

    private Text ammoText(ItemStack stack) {
        return Text.translatable(isSalt(stack) ? "message.supernatural.gun.ammo_salt" : "message.supernatural.gun.ammo",
                getAmmo(stack), gun.capacity);
    }

    /** Зміна кількості набоїв не повинна щоразу програвати анімацію діставання зброї. */
    @Override
    public boolean allowComponentsUpdateAnimation(PlayerEntity player, Hand hand, ItemStack oldStack, ItemStack newStack) {
        return false;
    }
    // ---------- постріл ----------
    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (getReloadEnd(stack) > 0) return TypedActionResult.fail(stack);
        if (player.getItemCooldownManager().isCoolingDown(this)) return TypedActionResult.fail(stack);
        if (getAmmo(stack) <= 0) {
            if (!world.isClient) {
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.8f, 1.5f);
                player.sendMessage(Text.translatable("message.supernatural.gun.empty"), true);
            }
            return TypedActionResult.fail(stack);
        }
        if (world instanceof ServerWorld sw && player instanceof ServerPlayerEntity sp) {
            fire(sw, sp, stack);
        }
        return TypedActionResult.consume(stack);
    }

    private void fire(ServerWorld sw, ServerPlayerEntity p, ItemStack stack) {
        setAmmo(stack, getAmmo(stack) - 1);
        p.getItemCooldownManager().set(this, Math.max(1, gun.cooldown));

        boolean salt = isSalt(stack);
        float damage = gun.pelletDamage() * (salt ? GunType.SALT_MOB_DAMAGE : 1.0f);
        Map<GhostEntity, Integer> ghosts = new HashMap<>(); // скільки сольових дробин влучило в кожного привида
        Vec3d eye = p.getEyePos();
        for (int i = 0; i < gun.pellets; i++) {
            Vec3d dir = spreadDirection(p, sw);
            Vec3d end = eye.add(dir.multiply(gun.range));

            BlockHitResult bhr = cast(sw, p, eye, end);
            if (gun.piercesBlock() && bhr.getType() != HitResult.Type.MISS) {
                Vec3d out = exit(bhr, dir);
                if (out.squaredDistanceTo(eye) < eye.squaredDistanceTo(end)) {
                    sw.spawnParticles(ParticleTypes.SOUL, out.x, out.y, out.z, 1, 0.05, 0.05, 0.05, 0.01);
                    bhr = cast(sw, p, out, end);
                }
            }
            double maxDistSq = bhr.getType() == HitResult.Type.MISS ? gun.range * (double) gun.range
                    : eye.squaredDistanceTo(bhr.getPos());
            Box box = p.getBoundingBox().stretch(dir.multiply(gun.range)).expand(1.0);
            EntityHitResult ehr = ProjectileUtil.raycast(p, eye, end, box,
                    e -> !e.isSpectator() && e.canHit() && e != p, maxDistSq);

            if (ehr != null) {
                Entity target = ehr.getEntity();
                if (gun == GunType.COLT && target instanceof GhostEntity g) {
                    g.banish(p);
                } else if (salt && target instanceof GhostEntity g) {
                    ghosts.merge(g, 1, Integer::sum);
                } else {
                    // Як в оригіналі: кулі ігнорують паузу невразливості, інакше зараховується лише перша дробина
                    target.timeUntilRegen = 0;
                    target.damage(sw.getDamageSources().playerAttack(p), damage);
                    target.timeUntilRegen = 0;
                }
                sw.spawnParticles(salt ? ParticleTypes.ITEM_SNOWBALL : ParticleTypes.CRIT, ehr.getPos().x, ehr.getPos().y, ehr.getPos().z, 3, 0.1, 0.1, 0.1, 0.02);
            } else if (bhr.getType() != HitResult.Type.MISS) {
                Vec3d h = bhr.getPos();
                sw.spawnParticles(ParticleTypes.SMOKE, h.x, h.y, h.z, 2, 0.05, 0.05, 0.05, 0.01);
            }
        }

        // постріл зараховується повністю, якщо влучила хоча б половина дробин
        ghosts.forEach((g, n) -> g.saltHit(p, gun.saltPower * Math.min(1.0f, n * 2.0f / gun.pellets)));

        // дульний спалах, звук, віддача
        Vec3d muzzle = eye.add(p.getRotationVec(1.0f).multiply(0.9));
        sw.spawnParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y - 0.1, muzzle.z, 3, 0.04, 0.04, 0.04, 0.01);
        sw.spawnParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y - 0.1, muzzle.z, 1, 0.02, 0.02, 0.02, 0.0);
        sw.playSound(null, p.getX(), p.getY(), p.getZ(), ModGuns.fireSound(gun), SoundCategory.PLAYERS, 1.2f, 1.0f);
        if (gun == GunType.COLT) GhostSounds.one(sw, p.getX(), p.getEyeY(), p.getZ(), "entity.firework_rocket.large_blast", 2.5f, 0.6f);
        ServerPlayNetworking.send(p, new GunNetworking.RecoilPayload(gun.recoilAngle * 0.5f));
        p.sendMessage(ammoText(stack), true);
    }

    private static BlockHitResult cast(ServerWorld sw, ServerPlayerEntity p, Vec3d from, Vec3d to) {
        return sw.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
    }

    /** Точка, де куля виходить із клітинки блока, в який влучила. */
    private static Vec3d exit(BlockHitResult hit, Vec3d dir) {
        Vec3d v = hit.getPos();
        for (int i = 0; i < 80; i++) {
            v = v.add(dir.multiply(0.025));
            if (i > 0 && !BlockPos.ofFloored(v).equals(hit.getBlockPos())) return v;
        }
        return v;
    }

    /** Розкид з Just Enough Guns: рівномірно в конусі з повним кутом gun.spread градусів. */
    private Vec3d spreadDirection(ServerPlayerEntity p, ServerWorld sw) {
        Vec3d forward = Vec3d.fromPolar(p.getPitch(), p.getYaw());
        Vec3d up = Vec3d.fromPolar(p.getPitch() - 90.0f, p.getYaw());
        Vec3d side = forward.crossProduct(up);
        double angle = sw.random.nextDouble() * Math.PI * 2;
        double r = Math.sqrt(sw.random.nextDouble()) * Math.tan(Math.toRadians(gun.spread * 0.5));
        return forward.add(up.multiply(Math.sin(angle) * r)).add(side.multiply(Math.cos(angle) * r)).normalize();
    }

    // ---------- перезарядка ----------
    public void startReload(ServerWorld sw, ServerPlayerEntity p, ItemStack stack) {
        if (getReloadEnd(stack) > 0) return;
        if (getAmmo(stack) >= gun.capacity) return;
        boolean salt = isSalt(stack);
        if (gun.needsAmmo() && !p.isCreative() && countAmmo(p, salt) <= 0) {
            String hint = countAmmo(p, !salt) <= 0 ? "no_ammo" : salt ? "only_normal" : "only_salt";
            p.sendMessage(Text.translatable("message.supernatural.gun." + hint), true);
            return;
        }
        setReloadEnd(stack, sw.getTime() + gun.reloadTicks(gun.capacity - getAmmo(stack)));
        sw.playSound(null, p.getX(), p.getY(), p.getZ(), ModGuns.reloadStartSound(gun), SoundCategory.PLAYERS, 1.0f, 1.0f);
        p.sendMessage(Text.translatable("message.supernatural.gun.reloading" + (salt ? "_salt" : "")), true);
    }

    /** V: повертає набої з магазину в інвентар і заряджає інший тип. */
    public void switchAmmo(ServerWorld sw, ServerPlayerEntity p, ItemStack stack) {
        if (getReloadEnd(stack) > 0 || !gun.needsAmmo()) return;
        boolean salt = isSalt(stack);
        if (!p.isCreative()) {
            if (countAmmo(p, !salt) <= 0) {
                p.sendMessage(Text.translatable("message.supernatural.gun." + (salt ? "no_normal" : "no_salt")), true);
                return;
            }
            if (getAmmo(stack) > 0) p.getInventory().offerOrDrop(new ItemStack(ammoItem(salt), getAmmo(stack)));
        }
        setAmmo(stack, 0);
        setSalt(stack, !salt);
        startReload(sw, p, stack);
    }

    private int countAmmo(PlayerEntity p, boolean salt) {
        int n = 0;
        Item ammo = ammoItem(salt);
        for (int i = 0; i < p.getInventory().size(); i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isOf(ammo)) n += s.getCount();
        }
        return n;
    }

    @Override
    public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (world.isClient || !(entity instanceof ServerPlayerEntity p)) return;
        long end = getReloadEnd(stack);
        if (end <= 0) return;
        if (!selected) { // зброю прибрали з руки: перезарядка скасована
            setReloadEnd(stack, 0);
            return;
        }
        if (world.getTime() < end) return;

        int need = gun.capacity - getAmmo(stack);
        int taken = 0;
        if (p.isCreative() || !gun.needsAmmo()) {
            taken = need;
        } else {
            Item ammo = ammoItem(isSalt(stack));
            for (int i = 0; i < p.getInventory().size() && taken < need; i++) {
                ItemStack s = p.getInventory().getStack(i);
                if (s.isOf(ammo)) {
                    int t = Math.min(s.getCount(), need - taken);
                    s.decrement(t);
                    taken += t;
                }
            }
        }
        setAmmo(stack, getAmmo(stack) + taken);
        setReloadEnd(stack, 0);
        world.playSound(null, p.getX(), p.getY(), p.getZ(), ModGuns.reloadEndSound(gun), SoundCategory.PLAYERS, 1.0f, 1.0f);
        p.sendMessage(ammoText(stack), true);
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.supernatural.gun.ammo", getAmmo(stack), gun.capacity));
        if (!gun.needsAmmo()) {
            tooltip.add(Text.translatable("tooltip.supernatural.gun.colt"));
            tooltip.add(Text.translatable("tooltip.supernatural.gun.controls_reload"));
            return;
        }
        tooltip.add(Text.translatable("tooltip.supernatural.gun.uses", Text.translatable("item.supernatural." + gun.ammoId(isSalt(stack)))));
        if (isSalt(stack)) tooltip.add(Text.translatable("tooltip.supernatural.gun.salt_power", String.valueOf(gun.saltPower)));
        if (gun.piercesBlock()) tooltip.add(Text.translatable("tooltip.supernatural.gun.pierce"));
        tooltip.add(Text.translatable("tooltip.supernatural.gun.controls"));
    }
}
