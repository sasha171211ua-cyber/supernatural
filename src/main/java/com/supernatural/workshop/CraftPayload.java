package com.supernatural.workshop;

import com.supernatural.SupernaturalMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Клієнт -> сервер: зібрати предмет за рецептом у відкритому верстаті. */
public record CraftPayload(Identifier recipe) implements CustomPayload {
    public static final CustomPayload.Id<CraftPayload> ID = new CustomPayload.Id<>(SupernaturalMod.id("workbench_craft"));
    public static final PacketCodec<ByteBuf, CraftPayload> CODEC =
            Identifier.PACKET_CODEC.xmap(CraftPayload::new, CraftPayload::recipe);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
