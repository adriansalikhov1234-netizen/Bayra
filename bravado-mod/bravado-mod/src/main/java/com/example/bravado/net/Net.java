package com.example.bravado.net;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.skills.Skill;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;

/** Регистрация пакетов и серверная обработка покупки навыка. */
public final class Net {

	public static void register() {
		PayloadTypeRegistry.playS2C().register(ProgressPayload.ID, ProgressPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(LearnPayload.ID, LearnPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(LearnPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			Entity e = player.getServerWorld().getEntityById(payload.entityId());
			// Проверки на сервере: тот ли это NPC, рядом ли игрок, корректен ли номер навыка
			if (!(e instanceof BravadoEntity b) || player.squaredDistanceTo(b) > 64) return;
			int idx = payload.skill();
			if (idx < 0 || idx >= Skill.values().length) return;
			b.learn(Skill.values()[idx]); // само проверит очки, максимум и родителя
			sendProgress(player, b, false); // в любом случае синхронизируем актуальное состояние
		});
	}

	public static void sendProgress(ServerPlayerEntity player, BravadoEntity b, boolean open) {
		ServerPlayNetworking.send(player, ProgressPayload.from(b.getId(), open, b.getProgress()));
	}

	private Net() {}
}
