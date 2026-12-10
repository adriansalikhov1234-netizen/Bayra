package com.example.bravado.client;

import com.example.bravado.entity.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

/** Клиентская точка входа: регистрирует рендерер NPC. */
public class BravadoClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(ModEntities.BRAVADO, BravadoRenderer::new);
	}
}
