package com.example.bravado;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.entity.mood.Mood;
import com.example.bravado.skills.BravadoProgress;
import com.example.bravado.skills.Skill;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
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
 * Отладочные команды (действуют на Хвастунов в радиусе 16 блоков):
 *   /bravado mood <idle|boast|aggro|panic|defeat>
 *   /bravado speak <true|false>
 *   /bravado xp <n>                    — выдать опыт (50 = очко навыка)
 *   /bravado learn <skill>             — изучить уровень навыка за очко
 *   /bravado fatigue <legs|sleep> <0..100>
 *   /bravado status                    — навыки, очки, усталость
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
										.executes(c -> setSpeak(c.getSource(), BoolArgumentType.getBool(c, "on")))))
						.then(CommandManager.literal("xp")
								.then(CommandManager.argument("n", IntegerArgumentType.integer(1, 5000))
										.executes(c -> giveXp(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))
						.then(CommandManager.literal("learn")
								.then(CommandManager.argument("skill", StringArgumentType.word())
										.suggests((c, b) -> CommandSource.suggestMatching(
												Arrays.stream(Skill.values()).map(s -> s.name().toLowerCase()), b))
										.executes(c -> learn(c.getSource(), StringArgumentType.getString(c, "skill")))))
						.then(CommandManager.literal("fatigue")
								.then(CommandManager.argument("kind", StringArgumentType.word())
										.suggests((c, b) -> CommandSource.suggestMatching(java.util.stream.Stream.of("legs", "sleep"), b))
										.then(CommandManager.argument("value", IntegerArgumentType.integer(0, 100))
												.executes(c -> setFatigue(c.getSource(), StringArgumentType.getString(c, "kind"),
														IntegerArgumentType.getInteger(c, "value"))))))
						.then(CommandManager.literal("status").executes(c -> status(c.getSource())))));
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

	private static int giveXp(ServerCommandSource src, int n) throws CommandSyntaxException {
		List<BravadoEntity> list = near(src);
		list.forEach(e -> e.gainXp(n));
		src.sendFeedback(() -> Text.literal("Выдано опыта: " + n + " (" + list.size() + " NPC)"), false);
		return list.size();
	}

	private static int learn(ServerCommandSource src, String name) throws CommandSyntaxException {
		Skill skill;
		try {
			skill = Skill.valueOf(name.toUpperCase());
		} catch (IllegalArgumentException ex) {
			src.sendError(Text.literal("Неизвестный навык: " + name));
			return 0;
		}
		List<BravadoEntity> list = near(src);
		int ok = 0;
		for (BravadoEntity e : list) if (e.learn(skill)) ok++;
		final int done = ok;
		if (ok == 0) src.sendError(Text.literal("Нельзя изучить: нет очков, максимум уровня или не изучен родительский навык"));
		else src.sendFeedback(() -> Text.literal("Навык " + skill + " улучшен (" + done + " NPC)"), false);
		return ok;
	}

	private static int setFatigue(ServerCommandSource src, String kind, int value) throws CommandSyntaxException {
		if (!kind.equals("legs") && !kind.equals("sleep")) {
			src.sendError(Text.literal("Нужно legs или sleep"));
			return 0;
		}
		List<BravadoEntity> list = near(src);
		for (BravadoEntity e : list) {
			if (kind.equals("legs")) e.getProgress().legs = value; else e.getProgress().sleep = value;
		}
		src.sendFeedback(() -> Text.literal("Усталость " + kind + " = " + value + " (" + list.size() + " NPC)"), false);
		return list.size();
	}

	private static int status(ServerCommandSource src) throws CommandSyntaxException {
		List<BravadoEntity> list = near(src);
		for (BravadoEntity e : list) {
			BravadoProgress p = e.getProgress();
			StringBuilder sb = new StringBuilder();
			for (Skill s : Skill.values()) if (p.level(s) > 0) sb.append(s.name().toLowerCase()).append('=').append(p.level(s)).append(' ');
			String line = String.format("Очки: %d, опыт: %d/%d, ноги: %.0f%%, сон: %.0f%%, HP: %.1f/%.0f | %s",
					p.getPoints(), p.getXp(), BravadoProgress.XP_PER_POINT, p.legs, p.sleep,
					e.getHealth(), e.getMaxHealth(), sb.length() == 0 ? "навыков нет" : sb.toString().trim());
			src.sendFeedback(() -> Text.literal(line), false);
		}
		return list.size();
	}

	private ModCommands() {}
}
