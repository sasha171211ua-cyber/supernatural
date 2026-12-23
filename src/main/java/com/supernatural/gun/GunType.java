package com.supernatural.gun;

/**
 * Характеристики зброї. Числа взяті з оригінального Just Enough Guns (data/jeg/guns/*.json):
 * damage — повна шкода пострілу (у дробовиків ділиться на кількість дробин), rate — тіки між пострілами,
 * salt — скільки ударів кочергою по привиду дорівнює один влучний постріл сольовим набоєм;
 * spread — розкид, recoil — кут віддачі, maxAmmo, reloadTimer/extra — час перезарядки.
 */
public enum GunType {
    //                                 id                      ammo              cap  damage pellets rate spread recoil reload extra manual range salt
    WATERPIPE_SHOTGUN("waterpipe_shotgun",     "handmade_shell", 1,  20.0f, 18,  8, 15.0f, 10.0f, 30,  0, false,  60, 1.0f),
    CUSTOM_SMG("custom_smg",                   "pistol_ammo",   24,   2.8f,  1,  2,  4.0f,  1.0f, 35, 10, false, 160, 0.25f),
    REVOLVER("revolver",                       "pistol_ammo",    8,   5.0f,  1,  3,  3.0f,  4.0f, 20, 40, true,  160, 0.25f),
    SEMI_AUTO_PISTOL("semi_auto_pistol",       "pistol_ammo",   10,   5.5f,  1,  2,  2.5f,  2.0f, 37, 13, false, 160, 0.25f),
    COMBAT_PISTOL("combat_pistol",             "pistol_ammo",   15,   6.5f,  1,  2,  1.5f,  2.0f, 37, 13, false, 160, 0.25f),
    DOUBLE_BARREL_SHOTGUN("double_barrel_shotgun", "handmade_shell", 2, 24.0f, 22, 8, 25.0f, 10.0f, 37, 13, true,  36, 1.0f),
    PUMP_SHOTGUN("pump_shotgun",               "shotgun_shell",  6,  20.0f, 12, 22, 10.0f, 10.0f, 18,  6, true,   60, 1.0f),
    REPEATING_SHOTGUN("repeating_shotgun",     "shotgun_shell",  8,  25.0f, 12, 22,  8.0f, 10.0f, 16, 10, true,   60, 1.0f),
    HOLY_SHOTGUN("holy_shotgun",               "spectre_round",  8,  23.0f, 10, 14,  8.0f,  8.0f, 16, 10, true,   80, 1.25f),
    BOLT_ACTION_RIFLE("bolt_action_rifle",     "rifle_ammo",     4,  21.0f,  1, 28,  0.25f, 4.0f, 20, 10, true,  160, 1.0f),
    INFANTRY_RIFLE("infantry_rifle",           "rifle_ammo",     8,  10.5f,  1,  3,  3.0f,  3.0f, 30, 10, false, 160, 0.5f),
    /** Кольт: лише в креативі, набоїв не потребує, будь-якого привида вбиває одним влучанням. */
    COLT("colt",                               null,             6,   5.0f,  1, 12,  1.0f,  9.0f, 20, 40, true,  160, 0);

    public final String id;
    public final String ammoId;
    public final int capacity;
    public final float totalDamage;
    public final int pellets;
    public final int cooldown;
    public final float spread;
    public final float recoilAngle;
    public final int reloadTimer;
    public final int reloadExtra;
    public final boolean manualReload; // true — набої завантажуються по одному
    public final int range;
    public final float saltPower;

    GunType(String id, String ammoId, int capacity, float totalDamage, int pellets, int cooldown, float spread,
            float recoilAngle, int reloadTimer, int reloadExtra, boolean manualReload, int range, float saltPower) {
        this.id = id;
        this.ammoId = ammoId;
        this.capacity = capacity;
        this.totalDamage = totalDamage;
        this.pellets = pellets;
        this.cooldown = cooldown;
        this.spread = spread;
        this.recoilAngle = recoilAngle;
        this.reloadTimer = reloadTimer;
        this.reloadExtra = reloadExtra;
        this.manualReload = manualReload;
        this.range = range;
        this.saltPower = saltPower;
    }

    /** Сольові набої завдають звичайним істотам лише десяту частину шкоди. */
    public static final float SALT_MOB_DAMAGE = 0.1f;

    /** Спектральні набої пролітають крізь один твердий блок. */
    public boolean piercesBlock() {
        return this == HOLY_SHOTGUN;
    }

    /** Кольт заряджається без набоїв. */
    public boolean needsAmmo() {
        return ammoId != null;
    }

    /** Ідентифікатор набою: звичайного або сольового. */
    public String ammoId(boolean salt) {
        return salt ? "salt_" + ammoId : ammoId;
    }

    /** Шкода однієї кулі/дробини (як в оригіналі: повна шкода ділиться на кількість снарядів). */
    public float pelletDamage() {
        return totalDamage / pellets;
    }

    /** Час перезарядки в тіках для заданої кількості відсутніх набоїв. */
    public int reloadTicks(int missing) {
        return manualReload ? reloadTimer * missing + reloadExtra : reloadTimer + reloadExtra;
    }
}
