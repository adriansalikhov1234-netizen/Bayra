package com.example.bravado.entity.ai;

import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.skills.BravadoProgress;
import com.example.bravado.talk.LineBank.Category;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.MathHelper;

import java.util.EnumSet;

/**
 * Дремота: когда сонливость почти на максимуме и драки нет, он замирает с закрытыми глазами,
 * по ходу сна сонливость и усталость ног падают. Любой удар будит (начинается драка).
 */
public class DozeGoal extends Goal {
	private final BravadoEntity b;
	private int startAt, endAt;

	public DozeGoal(BravadoEntity b) {
		this.b = b;
		setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
	}

	@Override
	public boolean canStart() {
		return !b.isInRealFight() && b.getProgress().sleep >= 95f;
	}

	@Override
	public boolean shouldContinue() {
		return !b.isInRealFight() && b.age < endAt;
	}

	@Override
	public void start() {
		startAt = b.age;
		endAt = b.age + b.getProgress().dozeTicks();
		b.getNavigation().stop();
		b.setDozing(true); // клиент по этому флагу закрывает глаза
		b.say(Category.SLEEPY);
	}

	@Override
	public void stop() {
		BravadoProgress p = b.getProgress();
		// Отдыхает пропорционально времени, которое успел проспать
		float done = MathHelper.clamp((b.age - startAt) / (float) Math.max(1, endAt - startAt), 0f, 1f);
		p.sleep = Math.max(0f, p.sleep - 100f * done);
		p.legs = Math.max(0f, p.legs - 60f * done);
		b.setDozing(false);
	}
}
