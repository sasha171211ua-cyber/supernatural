package com.supernatural.workshop;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringIdentifiable;

/** Рівні верстатів, як у Just Enough Guns. */
public enum Station implements StringIdentifiable {
    SCRAP("scrap"),
    GUNMETAL("gunmetal"),
    GUNNITE("gunnite"),
    BLUEPRINT("blueprint");

    public static final Codec<Station> CODEC = StringIdentifiable.createCodec(Station::values);

    public final String id;

    Station(String id) {
        this.id = id;
    }

    public String blockId() {
        return id + "_workbench";
    }

    @Override
    public String asString() {
        return id;
    }
}
