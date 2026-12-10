package com.example.bravado.entity.mood;

/**
 * Эмоциональное состояние NPC. Хранится в DataTracker как int (id),
 * сервер меняет его, клиент по нему выбирает брови/глаза/рот.
 */
public enum Mood {
	IDLE,    // спокойствие: ровные брови, закрытый рот
	BOAST,   // понты: одна бровь вверх, ухмылка
	AGGRO,   // агрессия до боя: брови сведены, рот открыт в крике
	PANIC,   // паника: брови «домиком», широкие глаза, дрожащий рот
	DEFEAT;  // поражение/оправдания: брови «домиком», грустный рот

	private static final Mood[] VALUES = values();

	public static Mood byId(int id) {
		return id >= 0 && id < VALUES.length ? VALUES[id] : IDLE;
	}
}
