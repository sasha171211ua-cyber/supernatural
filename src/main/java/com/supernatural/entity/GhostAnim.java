package com.supernatural.entity;

/** Стан анімації привида на клієнті: плавні переходи між позами й короткі разові рухи. Без класів гри. */
public final class GhostAnim {
    public enum State { IDLE, CHASE, RETREAT, WINDUP, DASH, BLOW, APPEAR, DYING, HIDDEN }

    public static final int SLASH = 10, TELEPORT = 10, EXHALE = 10, HURT = 8, APPEAR_TICKS = 25, BLOW_TICKS = 30, DYING_TICKS = 80;
    private static final State[] STATES = State.values();

    private final float[] now = new float[STATES.length], old = new float[STATES.length];
    private State state;
    private int stateTicks;
    private int slash = SLASH, teleport = TELEPORT, exhale = EXHALE, hurt = HURT;
    private boolean leftArm;

    public static State byId(int id) {
        return STATES[Math.floorMod(id, STATES.length)];
    }

    public void tick(State s) {
        boolean first = state == null;
        if (s != state) {
            if (state == State.BLOW && stateTicks >= BLOW_TICKS - 5) exhale = 0;
            state = s;
            stateTicks = 0;
        } else {
            stateTicks++;
        }
        for (int i = 0; i < now.length; i++) {
            float goal = i == s.ordinal() ? 1 : 0;
            old[i] = now[i];
            now[i] = first ? goal : approach(now[i], goal, s == State.WINDUP || s == State.DASH ? 0.34f : 0.17f);
            if (first) old[i] = goal;
        }
        if (slash < SLASH) slash++;
        if (teleport < TELEPORT) teleport++;
        if (exhale < EXHALE) exhale++;
        if (hurt < HURT) hurt++;
    }

    private static float approach(float v, float goal, float step) {
        return v < goal ? Math.min(goal, v + step) : Math.max(goal, v - step);
    }

    public void startSlash() {
        slash = 0;
        leftArm = !leftArm;
    }

    public void startTeleport() {
        teleport = 0;
    }

    public void startHurt() {
        hurt = 0;
    }

    public State state() {
        return state == null ? State.IDLE : state;
    }

    public boolean leftArm() {
        return leftArm;
    }

    /** Наскільки діє поза, 0–1. */
    public float weight(State s, float delta) {
        float v = old[s.ordinal()] + (now[s.ordinal()] - old[s.ordinal()]) * delta;
        return v * v * (3 - 2 * v);
    }

    /** Хід стану від 0 до 1 за length тіків. */
    public float progress(int length, float delta) {
        return Math.min(1, (stateTicks + delta) / length);
    }

    public float slash(float delta) {
        return part(slash, SLASH, delta);
    }

    public float teleport(float delta) {
        return part(teleport, TELEPORT, delta);
    }

    public float exhale(float delta) {
        return part(exhale, EXHALE, delta);
    }

    public float hurt(float delta) {
        return part(hurt, HURT, delta);
    }

    private static float part(int ticks, int length, float delta) {
        return ticks >= length ? 1 : Math.min(1, (ticks + delta) / length);
    }
}