package com.example.bravado.net;

import com.example.bravado.BravadoMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Клиент → сервер: «изучить навык» (skill — порядковый номер в enum Skill). */
public record LearnPayload(int entityId, int skill) implements CustomPayload {

	public static final Id<LearnPayload> ID = new Id<>(Identifier.of(BravadoMod.MOD_ID, "learn"));
	public static final PacketCodec<RegistryByteBuf, LearnPayload> CODEC = PacketCodec.of(
			(payload, buf) -> { buf.writeInt(payload.entityId()); buf.writeVarInt(payload.skill()); },
			buf -> new LearnPayload(buf.readInt(), buf.readVarInt()));

	@Override
	public Id<? extends CustomPayload> getId() { return ID; }
}
