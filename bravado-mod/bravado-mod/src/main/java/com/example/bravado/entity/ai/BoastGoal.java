package com.example.bravado.entity.ai;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.entity.mood.Mood;
import com.example.bravado.talk.LineBank.Category;
import net.minecraft.entity.ai.goal.Goal;

/**
 * Хвастовство: пока рядом игрок и драки нет, время от времени выдаёт громкую фразу.
 * Часть фраз — «заявления», которые потом он сам опровергнет при ударе (переобувание).
 * Одноразовая цель: сработала в start() и сразу завершается, поэтому ходьбе не мешает.
 */
public class BoastGoal extends Goal {
	private final BravadoEntity b;
	private int nextAt;

	public BoastGoal(BravadoEntity b) { this.b = b; }

	@Override
	public boolean canStart() {
		return !b.isInRealFight() && b.age >= nextAt && b.getWorld().getClosestPlayer(b, 12.0) != null;
	}

	@Override
	public boolean shouldContinue() { return false; }

	@Override
	public void start() {
		b.setMoodFor(Mood.BOAST, 80); // одна бровь вверх + ухмылка
		if (b.getRandom().nextFloat() < 0.6f) b.sayClaim(); else b.say(Category.BOAST);
		nextAt = b.age + (int) ((120 + b.getRandom().nextInt(140)) * b.getProgress().boastIntervalScale()); // 6–13 секунд, короче с «Красноречием»
	}
}
