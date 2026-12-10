package com.example.bravado.client.face;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Плавное состояние глаз одной сущности (только математика, без клиентских классов).
 * Хранит сглаженное направление взгляда и таймер моргания.
 */
public class FaceState {
	/** Сглаженный взгляд: x>0 — вправо на текстуре (влево для самого NPC), y>0 — вниз. Диапазон -1..1. */
	public float gazeX, gazeY;

	private float lastTime = Float.NaN;
	private float blinkStart = -100f; // начало текущего моргания
	private float nextBlink = -1f;    // когда начнётся следующее

	/** Длительность моргания в тиках. */
	private static final float BLINK_TICKS = 4f;

	/**
	 * @param time текущее время в тиках с долями (age + tickDelta)
	 * @param targetX желаемый взгляд по X (-1..1)
	 * @param targetY желаемый взгляд по Y (-1..1)
	 */
	public void update(float time, float targetX, float targetY) {
		float dt = Float.isNaN(lastTime) ? 1f : time - lastTime;
		if (dt < 0f || dt > 20f) dt = 1f; // защита от скачков времени
		lastTime = time;

		// Экспоненциальное сглаживание: зрачки «догоняют» цель, а не прыгают
		float k = 1f - (float) Math.exp(-dt * 0.35f);
		gazeX += (targetX - gazeX) * k;
		gazeY += (targetY - gazeY) * k;

		// Моргание через случайный интервал 2–6 секунд (40–120 тиков)
		if (nextBlink < 0f) {
			nextBlink = time + rnd(40, 120);
		} else if (time >= nextBlink) {
			blinkStart = time;
			nextBlink = time + BLINK_TICKS + rnd(40, 140);
		}
	}

	public boolean isBlinking(float time) {
		return time >= blinkStart && time < blinkStart + BLINK_TICKS;
	}

	private static float rnd(int min, int max) {
		return ThreadLocalRandom.current().nextInt(min, max + 1);
	}
}
