package com.example.bravado.entity.ai;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.entity.mood.Mood;
import com.example.bravado.talk.LineBank.Category;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.Hand;

import java.util.EnumSet;

/**
 * Комично слабый бой: подходит, замахивается, но 40% ударов мимо,
 * а попадания наносят мало урона. Оба значения растут с навыками ветки «Борьба».
 * Когда HP падает ниже порога, управление перехватывает PanicRetreatGoal (приоритет выше).
 */
public class FlopFightGoal extends Goal {
	private static final double REACH_SQ = 2.2 * 2.2;

	private final BravadoEntity b;
	private int nextAttackAt, nextRepathAt;

	public FlopFightGoal(BravadoEntity b) {
		this.b = b;
		setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		LivingEntity t = b.getTarget();
		return b.isInRealFight() && !b.hpLow() && t != null && t.isAlive();
	}

	@Override
	public boolean shouldContinue() {
		LivingEntity t = b.getTarget();
		return b.isInRealFight() && !b.hpLow() && t != null && t.isAlive() && b.squaredDistanceTo(t) < 32 * 32;
	}

	@Override
	public void start() {
		nextAttackAt = b.age + 15; // пауза перед первым ударом
	}

	@Override
	public void tick() {
		LivingEntity t = b.getTarget();
		if (t == null) return;
		b.getLookControl().lookAt(t, 30f, 30f);
		b.setMoodFor(Mood.AGGRO, 20);

		if (b.age >= nextRepathAt) {
			b.getNavigation().startMovingTo(t, 1.0);
			nextRepathAt = b.age + 10;
		}

		if (b.squaredDistanceTo(t) <= REACH_SQ && b.age >= nextAttackAt) {
			nextAttackAt = b.age + 30; // удар раз в 1.5 секунды
			b.swingHand(Hand.MAIN_HAND); // замах виден всегда: рот кричит
			// Шанс промаха: база 40%, снижается навыком «Меткий удар»
			if (b.getRandom().nextFloat() < b.getProgress().missChance()) {
				if (b.getRandom().nextFloat() < 0.3f) b.say(Category.MISS); // оправдание промаха
			} else {
				b.tryAttack(t);
			}
		}
	}

	@Override
	public void stop() {
		b.getNavigation().stop();
		LivingEntity t = b.getTarget();
		// Цель погибла, а сам он в порядке — победа (и хвастовство)
		if (b.isInRealFight() && !b.hpLow() && (t == null || !t.isAlive())) {
			b.endFight(BravadoEntity.Outcome.WIN);
		}
	}
}
