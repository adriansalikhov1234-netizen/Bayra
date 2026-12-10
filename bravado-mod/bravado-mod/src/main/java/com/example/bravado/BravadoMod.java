package com.example.bravado;

import com.example.bravado.entity.ModEntities;
import com.example.bravado.item.ModItems;
import com.example.bravado.net.Net;
import com.example.bravado.talk.LineBank;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BravadoMod implements ModInitializer {
	public static final String MOD_ID = "bravado";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LineBank.load();
		Net.register();
		ModEntities.register();
		ModItems.register();
		ModCommands.register();
	}
}
