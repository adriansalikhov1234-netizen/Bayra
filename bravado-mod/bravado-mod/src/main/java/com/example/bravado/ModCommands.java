package com.example.bravado;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.entity.mood.Mood;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.Arrays;
import java.util.List;

/**
 * Отладочные команды для проверки лица без ИИ:
 *   /bravado mood <idle|boast|aggro|panic|defeat>
 *   /bravado speak <true|false>
 * Действуют на всех Хвастунов в радиусе 16 блоков.
 */
public final class ModCommands {

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) -> dispatcher.register(
				CommandManager.literal("bravado")
						.requires(s -> s.hasPermissionLevel(2))
						.then(CommandManager.literal("mood")
								.then(CommandManager.argument("name", StringArgumentType.word())
										.suggests((c, b) -> CommandSource.suggestMatching(
												Arrays.stream(Mood.values()).map(m -> m.name().toLowerCase()), b))
										.executes(c -> setMood(c.getSource(), StringArgumentType.getString(c, "name")))))
						.then(CommandManager.literal("speak")
								.then(CommandManager.argument("on", BoolArgumentType.bool())
										.executes(c -> setSpeak(c.getSource(), BoolArgumentType.getBool(c, "on")))))));
	}

	private static List<BravadoEntity> near(ServerCommandSource src) throws CommandSyntaxException {
		ServerPlayerEntity p = src.getPlayerOrThrow();
		return p.getServerWorld().getEntitiesByClass(BravadoEntity.class, p.getBoundingBox().expand(16), e -> true);
	}

	private static int setMood(ServerCommandSource src, String name) throws CommandSyntaxException {
		Mood mood;
		try {
			mood = Mood.valueOf(name.toUpperCase());
		} catch (IllegalArgumentException ex) {
			src.sendError(Text.literal("Неизвестное настроение: " + name));
			return 0;
		}
		List<BravadoEntity> list = near(src);
		list.forEach(e -> e.setMoodFor(mood, 600)); // 30 секунд, потом вернётся к обычному
		src.sendFeedback(() -> Text.literal("Настроение " + mood + " для " + list.size() + " NPC"), false);
		return list.size();
	}

	private static int setSpeak(ServerCommandSource src, boolean on) throws CommandSyntaxException {
		List<BravadoEntity> list = near(src);
		list.forEach(e -> e.setSpeakingManual(on));
		src.sendFeedback(() -> Text.literal("Говорит: " + on + " (" + list.size() + " NPC)"), false);
		return list.size();
	}

	private ModCommands() {}
}
