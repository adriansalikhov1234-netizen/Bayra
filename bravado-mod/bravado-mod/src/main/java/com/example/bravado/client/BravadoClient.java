package com.example.bravado.client;

import com.example.bravado.client.gui.SkillBookScreen;
import com.example.bravado.entity.ModEntities;
import com.example.bravado.net.ProgressPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

/** Клиентская точка входа: рендерер NPC и приём снимка прогресса для книги навыков. */
public class BravadoClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(ModEntities.BRAVADO, BravadoRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(ProgressPayload.ID,
				(payload, context) -> SkillBookScreen.handle(context.client(), payload));
	}
}
