package com.example.bravado.entity.ai;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.entity.mood.Mood;
import com.example.bravado.talk.LineBank.Category;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * Паника при низком HP: бежит от обидчика, выкрикивает панические реплики,
 * затем драка засчитывается как поражение и он оправдывается в чат.
 */
public class PanicRetreatGoal extends Goal {
	private static final int MAX_FLEE_TICKS = 200;

	private final BravadoEntity b;
	private int startedAt, nextRepathAt, nextLineAt;

	public PanicRetreatGoal(BravadoEntity b) {
		this.b = b;
		setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		LivingEntity t = b.getTarget();
		return b.isInRealFight() && b.hpLow() && t != null && t.isAlive();
	}

	@Override
	public boolean shouldContinue() {
		LivingEntity t = b.getTarget();
		return b.isFleeing() && t != null && t.isAlive()
				&& b.age - startedAt < MAX_FLEE_TICKS && b.squaredDistanceTo(t) < 18 * 18;
	}

	@Override
	public void start() {
		startedAt = b.age;
		nextRepathAt = b.age;
		nextLineAt = b.age + 50;
		b.setFleeing(true);
		b.setMoodFor(Mood.PANIC, 20);
		// Первая реплика отступления: «тактический отход — это база»
		b.sayNow(com.example.bravado.talk.LineBank.pick(Category.RETREAT, b.getRandom()));
	}

	@Override
	public void tick() {
		LivingEntity t = b.getTarget();
		if (t == null) return;
		b.setMoodFor(Mood.PANIC, 20); // брови «домиком», широкие глаза, дрожащий рот

		if (b.age >= nextRepathAt) {
			// Точка в 10 блоках в сторону от врага + небольшой случайный разброс, чтобы бежал не по прямой
			Vec3d away = b.getPos().subtract(t.getPos());
			away = new Vec3d(away.x, 0, away.z).normalize().multiply(10);
			double jitter = (b.getRandom().nextDouble() - 0.5) * 6;
			b.getNavigation().startMovingTo(b.getX() + away.x + jitter, b.getY(), b.getZ() + away.z - jitter, b.getProgress().fleeSpeed()); // навык «Тактик»
			nextRepathAt = b.age + 10;
		}
		if (b.age >= nextLineAt) {
			b.say(Category.PANIC);
			nextLineAt = b.age + 60;
		}
	}

	@Override
	public void stop() {
		b.getNavigation().stop();
		// Убежал или цель пропала — драка проиграна, начинаются оправдания
		b.endFight(BravadoEntity.Outcome.DEFEAT);
	}
}
