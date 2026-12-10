package com.example.bravado.item;

import com.example.bravado.BravadoMod;
import com.example.bravado.entity.ModEntities;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModItems {
	/** Яйцо призыва для тестов (цвета — кожа и волосы со скина). */
	public static final Item SPAWN_EGG = Registry.register(Registries.ITEM,
			Identifier.of(BravadoMod.MOD_ID, "spawn_egg"),
			new SpawnEggItem(ModEntities.BRAVADO, 0xB4846D, 0x2B1E0D, new Item.Settings()));

	public static void register() {
		ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(SPAWN_EGG));
	}

	private ModItems() {}
}
