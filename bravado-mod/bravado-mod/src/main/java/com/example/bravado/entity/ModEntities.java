package com.example.bravado.entity;

import com.example.bravado.BravadoMod;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModEntities {
	public static final EntityType<BravadoEntity> BRAVADO = Registry.register(
			Registries.ENTITY_TYPE,
			Identifier.of(BravadoMod.MOD_ID, "bravado"),
			EntityType.Builder.create(BravadoEntity::new, SpawnGroup.CREATURE)
					.dimensions(0.6f, 1.8f) // размеры обычного игрока
					.build("bravado"));

	public static void register() {
		FabricDefaultAttributeRegistry.register(BRAVADO, BravadoEntity.createAttributes());
	}

	private ModEntities() {}
}
