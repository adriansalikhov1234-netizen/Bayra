package com.example.bravado.talk;

import com.example.bravado.BravadoMod;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.math.random.Random;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Банк реплик, загружается из assets/bravado/lines/ru_ru.json.
 * Читается как ресурс из jar (работает и на сервере, и на клиенте).
 */
public final class LineBank {

	/** Категории реплик; ключ в json — имя в нижнем регистре. */
	public enum Category { BOAST, PROVOKE, HIT_TAKEN, PANIC, RETREAT, EXCUSE, WIN, MISS, TIRED, SLEEPY }

	/** Пара для «переобувания»: сначала громкое заявление, потом противоположное. */
	public record Pair(String claim, String retort) {}

	private static final Map<Category, List<String>> LINES = new EnumMap<>(Category.class);
	private static final Map<Category, Integer> LAST = new EnumMap<>(Category.class);
	private static final List<Pair> PAIRS = new ArrayList<>();
	private static int lastPair = -1;

	public static void load() {
		LINES.clear();
		PAIRS.clear();
		String path = "/assets/" + BravadoMod.MOD_ID + "/lines/ru_ru.json";
		try (InputStream in = LineBank.class.getResourceAsStream(path)) {
			if (in == null) {
				BravadoMod.LOGGER.warn("Не найден файл реплик {}", path);
				return;
			}
			JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			for (Category c : Category.values()) {
				List<String> list = new ArrayList<>();
				if (root.has(c.name().toLowerCase())) {
					for (JsonElement e : root.getAsJsonArray(c.name().toLowerCase())) list.add(e.getAsString());
				}
				LINES.put(c, list);
			}
			JsonArray pairs = root.has("contradictions") ? root.getAsJsonArray("contradictions") : new JsonArray();
			for (JsonElement e : pairs) {
				JsonObject o = e.getAsJsonObject();
				PAIRS.add(new Pair(o.get("claim").getAsString(), o.get("retort").getAsString()));
			}
		} catch (Exception ex) {
			BravadoMod.LOGGER.error("Ошибка чтения реплик", ex);
		}
	}

	/** Случайная реплика категории; подряд одну и ту же не повторяет. */
	public static String pick(Category c, Random rnd) {
		List<String> list = LINES.getOrDefault(c, List.of());
		if (list.isEmpty()) return "...";
		int i = rnd.nextInt(list.size());
		if (list.size() > 1 && LAST.getOrDefault(c, -1) == i) i = (i + 1) % list.size();
		LAST.put(c, i);
		return list.get(i);
	}

	/** Случайная пара «заявление → опровержение», либо null, если пар нет. */
	public static Pair pickPair(Random rnd) {
		if (PAIRS.isEmpty()) return null;
		int i = rnd.nextInt(PAIRS.size());
		if (PAIRS.size() > 1 && i == lastPair) i = (i + 1) % PAIRS.size();
		lastPair = i;
		return PAIRS.get(i);
	}

	private LineBank() {}
}
