package com.supernatural.entity;

import com.supernatural.ghost.GhostType;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

/** Голоси привидів: кожен звук складено з кількох звуків гри, зсунутих за висотою. */
public final class GhostSounds {
    public enum Cue { IDLE, START, ATTACK, HURT, SCREAM }

    public record Layer(String id, float volume, float pitch) {
    }

    private static final Layer[] NONE = {};

    private GhostSounds() {
    }

    private static Layer l(String id, float volume, float pitch) {
        return new Layer(id, volume, pitch);
    }

    private static Layer[] of(Layer... layers) {
        return layers;
    }

    public static Layer[] layers(GhostType t, Cue cue) {
        return switch (t) {
            case NORMAL -> switch (cue) { // зітхання й стогін
                case IDLE -> of(l("entity.ghast.ambient", 0.35f, 0.65f), l("particle.soul_escape", 0.9f, 0.7f));
                case START -> NONE;
                case ATTACK -> of(l("entity.ghast.hurt", 0.5f, 1.25f), l("particle.soul_escape", 0.8f, 1.2f));
                case HURT -> of(l("entity.ghast.hurt", 0.6f, 0.75f));
                case SCREAM -> of(l("entity.ghast.scream", 0.9f, 0.6f), l("entity.ghast.death", 0.8f, 0.55f));
            };
            case EVIL -> switch (cue) { // тріск вогню й хрип
                case IDLE -> of(l("entity.blaze.ambient", 0.7f, 0.6f), l("block.fire.ambient", 1.0f, 0.9f));
                case START -> NONE;
                case ATTACK -> of(l("entity.blaze.shoot", 0.5f, 0.75f));
                case HURT -> of(l("entity.blaze.hurt", 0.8f, 0.7f));
                case SCREAM -> of(l("entity.blaze.death", 1.0f, 0.55f), l("entity.ghast.scream", 0.8f, 0.8f), l("item.firecharge.use", 0.8f, 0.6f));
            };
            case STRONG -> switch (cue) { // брязкіт обладунку й гарчання
                case IDLE -> of(l("entity.ravager.ambient", 0.5f, 0.65f), l("entity.iron_golem.step", 0.9f, 0.7f));
                case START -> NONE;
                case ATTACK -> of(l("entity.iron_golem.attack", 0.8f, 0.75f));
                case HURT -> of(l("entity.iron_golem.hurt", 0.7f, 0.75f));
                case SCREAM -> of(l("entity.ravager.roar", 1.0f, 0.7f), l("entity.iron_golem.death", 0.9f, 0.7f));
            };
            case ANCIENT -> switch (cue) { // скрип кісток і коріння, ріг на початку бою
                case IDLE -> of(l("entity.skeleton.ambient", 0.7f, 0.5f), l("block.mangrove_roots.step", 1.0f, 0.55f));
                case START -> of(l("item.goat_horn.sound.2", 1.4f, 0.6f));
                case ATTACK -> of(l("block.wood.break", 1.0f, 0.6f), l("entity.skeleton.hurt", 0.7f, 0.55f));
                case HURT -> of(l("entity.skeleton.hurt", 0.9f, 0.5f), l("block.bone_block.break", 1.0f, 0.7f));
                case SCREAM -> of(l("entity.warden.roar", 0.9f, 0.75f), l("block.bone_block.break", 1.0f, 0.5f), l("block.wood.break", 1.0f, 0.5f));
            };
            case CURSED -> switch (cue) { // ланцюги й шепіт
                case IDLE -> of(l("block.chain.step", 1.0f, 0.55f), l("block.chain.place", 0.6f, 0.5f), l("particle.soul_escape", 0.7f, 0.5f));
                case START -> of(l("block.chain.break", 1.0f, 0.5f));
                case ATTACK -> of(l("block.chain.break", 1.0f, 0.8f), l("block.chain.hit", 1.0f, 1.2f));
                case HURT -> of(l("block.chain.hit", 1.0f, 0.6f), l("entity.vex.hurt", 0.6f, 0.5f));
                case SCREAM -> of(l("entity.enderman.scream", 0.9f, 0.55f), l("block.chain.break", 1.0f, 0.5f));
            };
            case PEACEFUL -> switch (cue) { // кришталевий дзвін; замість крику — спокійне зітхання
                case IDLE -> of(l("block.amethyst_block.chime", 0.9f, 0.8f), l("entity.allay.ambient_without_item", 0.3f, 0.7f));
                case START, ATTACK -> NONE;
                case HURT -> of(l("block.amethyst_block.hit", 0.8f, 0.8f));
                case SCREAM -> of(l("particle.soul_escape", 1.0f, 0.6f), l("block.amethyst_block.resonate", 0.9f, 0.7f), l("block.amethyst_block.chime", 1.0f, 0.6f));
            };
        };
    }

    /** volume більше 1 розносить звук далі. */
    public static void play(World w, double x, double y, double z, GhostType t, Cue cue, float volume) {
        float shift = 0.94f + w.random.nextFloat() * 0.12f;
        for (Layer l : layers(t, cue)) one(w, x, y, z, l.id(), l.volume() * volume, l.pitch() * shift);
    }

    public static void one(World w, double x, double y, double z, String id, float volume, float pitch) {
        SoundEvent s = Registries.SOUND_EVENT.get(Identifier.of("minecraft", id));
        if (s != null) w.playSound(null, x, y, z, s, SoundCategory.HOSTILE, volume, Math.max(0.5f, pitch));
    }
}
