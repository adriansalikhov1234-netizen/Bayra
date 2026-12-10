package com.example.bravado.entity.ai;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.entity.mood.Mood;
import com.example.bravado.talk.LineBank.Category;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;

import java.util.Comparator;
import java.util.EnumSet;

/**
 * Провокация до драки. Цель — ближайший враждебный моб (кроме крипера) или игрок.
 * Ходит кругами на средней дистанции и дразнится. С мобом дело доходит до драки
 * (после пары реплик он сам идёт в атаку), игрока он только дразнит — бьёт его
 * лишь в ответ на удар (см. BravadoEntity.damage).
 */
public class ProvokeGoal extends Goal {
	private final BravadoEntity b;
	private LivingEntity target;
	private int nextLineAt, lines, sideFlipAt;
	private float side = 0.5f;

	public ProvokeGoal(BravadoEntity b) {
		this.b = b;
		setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	private LivingEntity findTarget() {
		LivingEntity mob = b.getWorld()
				.getEntitiesByClass(HostileEntity.class, b.getBoundingBox().expand(12),
						m -> m.isAlive() && !(m instanceof CreeperEntity))
				.stream().min(Comparator.comparingDouble(b::squaredDistanceTo)).orElse(null);
		if (mob != null) return mob;
		PlayerEntity p = b.getWorld().getClosestPlayer(b, 9.0);
		return p != null && p.isAlive() ? p : null;
	}

	@Override
	public boolean canStart() {
		if (b.isInRealFight()) return false;
		target = findTarget();
		return target != null;
	}

	@Override
	public boolean shouldContinue() {
		return !b.isInRealFight() && target != null && target.isAlive() && b.squaredDistanceTo(target) < 14 * 14;
	}

	@Override
	public void start() {
		lines = 0;
		nextLineAt = b.age; // первая реплика сразу
	}

	@Override
	public void tick() {
		b.getLookControl().lookAt(target, 30f, 30f);
		b.setMoodFor(Mood.AGGRO, 20); // брови сведены, рот открыт в крике

		double d = Math.sqrt(b.squaredDistanceTo(target));
		if (b.age >= sideFlipAt) { side = -side; sideFlipAt = b.age + 40; } // меняет сторону каждые 2 секунды
		if (d > 4.5) {
			b.getNavigation().startMovingTo(target, 1.0);
		} else if (d < 2.5) {
			b.getNavigation().stop();
			b.getMoveControl().strafeTo(-0.5f, 0f); // пятится — дразнится, но не лезет
		} else {
			b.getNavigation().stop();
			b.getMoveControl().strafeTo(0f, side);  // ходит кругами
		}

		if (b.age >= nextLineAt) {
			b.say(Category.PROVOKE);
			lines++;
			nextLineAt = b.age + 80 + b.getRandom().nextInt(80);
		}

		// Против моба после пары реплик «заводит» его и сам лезет в драку
		if (target instanceof HostileEntity mob && lines >= 2 && d < 6) {
			mob.setTarget(b);
			b.startFight(mob);
		}
	}

	@Override
	public void stop() {
		b.getNavigation().stop();
		target = null;
	}
}
