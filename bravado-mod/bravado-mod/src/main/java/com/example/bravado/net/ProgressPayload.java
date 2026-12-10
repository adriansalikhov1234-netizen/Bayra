package com.example.bravado.net;

import com.example.bravado.BravadoMod;
import com.example.bravado.skills.BravadoProgress;
import com.example.bravado.skills.Skill;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Сервер → клиент: снимок прогресса NPC.
 * open=true — открыть книгу (после ПКМ по NPC), false — просто обновить уже открытую (после покупки навыка).
 */
public record ProgressPayload(int entityId, boolean open, int[] levels, int xp, int points, float legs, float sleep)
		implements CustomPayload {

	public static final Id<ProgressPayload> ID = new Id<>(Identifier.of(BravadoMod.MOD_ID, "progress"));
	public static final PacketCodec<RegistryByteBuf, ProgressPayload> CODEC =
			PacketCodec.of((payload, buf) -> payload.write(buf), buf -> read(buf));

	public static ProgressPayload from(int entityId, boolean open, BravadoProgress p) {
		return new ProgressPayload(entityId, open, p.levelsCopy(), p.getXp(), p.getPoints(), p.legs, p.sleep);
	}

	private void write(PacketByteBuf buf) {
		buf.writeInt(entityId);
		buf.writeBoolean(open);
		buf.writeVarInt(levels.length);
		for (int l : levels) buf.writeVarInt(l);
		buf.writeVarInt(xp);
		buf.writeVarInt(points);
		buf.writeFloat(legs);
		buf.writeFloat(sleep);
	}

	private static ProgressPayload read(PacketByteBuf buf) {
		int id = buf.readInt();
		boolean open = buf.readBoolean();
		int n = buf.readVarInt();
		int[] levels = new int[Math.min(n, Skill.values().length * 2)];
		for (int i = 0; i < n; i++) {
			int v = buf.readVarInt();
			if (i < levels.length) levels[i] = v;
		}
		return new ProgressPayload(id, open, levels, buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat());
	}

	/** Собирает клиентскую копию прогресса из пакета. */
	public BravadoProgress toProgress() {
		BravadoProgress p = new BravadoProgress();
		p.setAll(levels, xp, points, legs, sleep);
		return p;
	}

	@Override
	public Id<? extends CustomPayload> getId() { return ID; }
}
