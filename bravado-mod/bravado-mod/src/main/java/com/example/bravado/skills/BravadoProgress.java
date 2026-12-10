package com.example.bravado.skills;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.MathHelper;

import static com.example.bravado.skills.Skill.*;

/**
 * Прогресс NPC: уровни навыков, опыт, очки навыков и усталость.
 * Не зависит от рендера и сети, поэтому его же будет показывать GUI.
 * Все формулы эффектов собраны здесь — их легко подкручивать для баланса.
 */
public class BravadoProgress {
	/** Опыта на одно очко навыка. */
	public static final int XP_PER_POINT = 50;

	private final int[] levels = new int[Skill.values().length];
	private int xp, points;

	/** Усталость ног и сонливость, 0..100. */
	public float legs, sleep;

	// ------------------------------------------------------------ прогресс
	public int level(Skill s) { return levels[s.ordinal()]; }
	public int getXp() { return xp; }
	public int getPoints() { return points; }

	/** Добавить опыт. Возвращает, сколько очков навыков получено. */
	public int addXp(int amount) {
		xp += amount;
		int gained = 0;
		while (xp >= XP_PER_POINT && points < 99) {
			xp -= XP_PER_POINT;
			points++;
			gained++;
		}
		return gained;
	}

	/** Можно ли изучить следующий уровень: есть очко, не максимум, родитель изучен. */
	public boolean canLearn(Skill s) {
		return points > 0 && level(s) < s.maxLevel() && (s.parent() == null || level(s.parent()) >= 1);
	}

	public boolean learn(Skill s) {
		if (!canLearn(s)) return false;
		levels[s.ordinal()]++;
		points--;
		return true;
	}

	// ------------------------------------------------------------ Борьба
	public double attackDamage() { return 1.0 + 0.75 * level(WARMUP); }
	public float missChance() { return Math.max(0.05f, 0.40f - 0.10f * level(AIM)); }
	public double maxHealth() { return 20.0 + 2.0 * level(NECK); }
	/** Доля HP, ниже которой начинается паника (30% → 15% на максимуме). */
	public float panicFraction() { return 0.30f - 0.05f * level(COURAGE); }

	// ------------------------------------------------------------ Ум
	public double followRange() { return 24.0 + 8.0 * level(SHARP_EYE); }
	/** Сколько тиков после громкого заявления он ещё готов «переобуться». */
	public int retortWindow() { return 400 + 200 * level(CUNNING); }
	public double fleeSpeed() { return 1.5 + 0.15 * level(TACTICIAN); }
	public int speechCooldown() { return Math.max(16, 40 - 8 * level(ELOQUENCE)); }
	public float boastIntervalScale() { return 1.0f - 0.15f * level(ELOQUENCE); }

	// ------------------------------------------------------------ Выносливость
	/** Прирост усталости ног на 1 пройденный блок. */
	public float legsGainPerBlock() { return 0.35f * (1.0f - 0.2f * level(WALKER)); }
	/** Прирост сонливости за тик: без навыков 100 за игровые сутки (24000 тиков). */
	public float sleepGainPerTick() { return (100f / 24000f) * (1.0f - 0.2f * level(NIGHT_OWL)); }
	/** Длительность дремоты в тиках. */
	public int dozeTicks() { return Math.max(120, 300 - 60 * level(LIGHT_SLEEP)); }

	/** Множитель скорости с учётом усталости: от 1.0 (бодр) до 0.4 (еле ползёт). */
	public double speedFactor() {
		double legsSlow = MathHelper.clamp((legs - 60f) / 40f, 0f, 1f) * 0.35 * (1.0 - 0.2 * level(MARATHON));
		double sleepSlow = MathHelper.clamp((sleep - 70f) / 30f, 0f, 1f) * 0.25;
		double total = (legsSlow + sleepSlow) * (1.0 - 0.25 * level(IRON_LEGS));
		return Math.max(0.4, 1.0 - total);
	}

	// ------------------------------------------------------------ синхронизация с клиентом
	public int[] levelsCopy() { return levels.clone(); }

	/** Заполняет прогресс из сетевого снимка (на клиенте). */
	public void setAll(int[] newLevels, int xp, int points, float legs, float sleep) {
		for (int i = 0; i < levels.length; i++) {
			levels[i] = i < newLevels.length ? MathHelper.clamp(newLevels[i], 0, Skill.values()[i].maxLevel()) : 0;
		}
		this.xp = xp; this.points = points; this.legs = legs; this.sleep = sleep;
	}

	// ------------------------------------------------------------ сохранение
	public void writeNbt(NbtCompound nbt) {
		nbt.putIntArray("levels", levels);
		nbt.putInt("xp", xp);
		nbt.putInt("points", points);
		nbt.putFloat("legs", legs);
		nbt.putFloat("sleep", sleep);
	}

	public void readNbt(NbtCompound nbt) {
		int[] saved = nbt.getIntArray("levels");
		for (int i = 0; i < levels.length; i++) {
			levels[i] = i < saved.length ? MathHelper.clamp(saved[i], 0, Skill.values()[i].maxLevel()) : 0;
		}
		xp = nbt.getInt("xp");
		points = nbt.getInt("points");
		legs = nbt.getFloat("legs");
		sleep = nbt.getFloat("sleep");
	}
}
