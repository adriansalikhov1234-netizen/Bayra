package com.example.bravado.entity;

import com.example.bravado.entity.ai.BoastGoal;
import com.example.bravado.entity.ai.DozeGoal;
import com.example.bravado.entity.ai.FlopFightGoal;
import com.example.bravado.entity.ai.PanicRetreatGoal;
import com.example.bravado.entity.ai.ProvokeGoal;
import com.example.bravado.entity.mood.Mood;
import com.example.bravado.net.Net;
import com.example.bravado.skills.BravadoProgress;
import com.example.bravado.skills.Skill;
import com.example.bravado.talk.LineBank;
import com.example.bravado.talk.LineBank.Category;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

/**
 * NPC-хвастун. Здесь живёт общее состояние (настроение, речь, «в драке ли»),
 * а поведение вынесено в Goal'ы пакета entity.ai.
 *
 * Жизненный цикл: болтает и хвастается → провоцирует → (первый удар) → слабо дерётся
 * → при HP < 30% паникует и убегает → оправдывается.
 */
public class BravadoEntity extends PathAwareEntity {

	/** Исход драки. */
	public enum Outcome { DEFEAT, WIN, NEUTRAL }

	// Настроение (id из Mood) — синхронизируется на клиент для рендера лица
	private static final TrackedData<Integer> MOOD =
			DataTracker.registerData(BravadoEntity.class, TrackedDataHandlerRegistry.INTEGER);
	// Сейчас «говорит» — по этому флагу рот открывается и закрывается (липсинк)
	private static final TrackedData<Boolean> SPEAKING =
			DataTracker.registerData(BravadoEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	// Дремлет — клиент закрывает глаза
	private static final TrackedData<Boolean> DOZING =
			DataTracker.registerData(BravadoEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	private boolean inRealFight = false; // началась настоящая драка (до этого — только понты)
	private boolean fleeing = false;     // сейчас убегает (ставит PanicRetreatGoal)

	private int moodUntil;     // до какого тика держится настроение, потом сбрасывается само
	private int speakTicks;    // сколько ещё тиков рот двигается
	private int sayCooldown;   // пауза между репликами, чтобы не спамить чат

	// Прогресс: навыки, опыт, усталость
	private final BravadoProgress progress = new BravadoProgress();
	private double lastX, lastZ, walkedBlocks;
	private boolean tiredWarned, sleepyWarned;

	// «Переобувание»: после громкого заявления запоминаем опровержение
	private String pendingRetort;
	private int claimedAt, retortExpiresAt;

	public BravadoEntity(EntityType<? extends PathAwareEntity> type, World world) {
		super(type, world);
	}

	public static DefaultAttributeContainer.Builder createAttributes() {
		return PathAwareEntity.createMobAttributes()
				.add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
				.add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.28)
				// Комично слабый урон — по ТЗ он почти всегда проигрывает
				.add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 1.0)
				.add(EntityAttributes.GENERIC_FOLLOW_RANGE, 24.0);
	}

	@Override
	protected void initGoals() {
		// Меньше число — выше приоритет. Паника перебивает драку, драка — провокации и т.д.
		goalSelector.add(0, new SwimGoal(this));
		goalSelector.add(1, new PanicRetreatGoal(this));
		goalSelector.add(2, new FlopFightGoal(this));
		goalSelector.add(3, new DozeGoal(this)); // хочет спать — дремлет, если не дерётся
		goalSelector.add(4, new ProvokeGoal(this));
		goalSelector.add(5, new BoastGoal(this));
		goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
		goalSelector.add(7, new WanderAroundFarGoal(this, 0.8));
		goalSelector.add(8, new LookAroundGoal(this));
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(MOOD, Mood.IDLE.ordinal());
		builder.add(SPEAKING, false);
		builder.add(DOZING, false);
	}

	// ------------------------------------------------------------ состояние
	public Mood getMood() { return Mood.byId(dataTracker.get(MOOD)); }
	public void setMood(Mood mood) { dataTracker.set(MOOD, mood.ordinal()); }
	public boolean isSpeaking() { return dataTracker.get(SPEAKING); }
	public void setSpeaking(boolean v) { dataTracker.set(SPEAKING, v); }
	public boolean isInRealFight() { return inRealFight; }
	public boolean isDozing() { return dataTracker.get(DOZING); }
	public void setDozing(boolean v) { dataTracker.set(DOZING, v); }
	public boolean isFleeing() { return fleeing; }
	public void setFleeing(boolean v) { fleeing = v; }

	/** Здоровья мало — пора паниковать. */
	public boolean hpLow() { return getHealth() < getMaxHealth() * progress.panicFraction(); }

	/** Ставит настроение на N тиков; по истечении оно само вернётся к базовому (см. tick). */
	public void setMoodFor(Mood mood, int ticks) {
		setMood(mood);
		moodUntil = age + ticks;
	}

	/** Ручной режим речи для команды отладки (без таймера). */
	public void setSpeakingManual(boolean on) {
		speakTicks = 0;
		setSpeaking(on);
	}

	// ------------------------------------------------------------ речь
	/** Сказать реплику категории, если не мешает пауза. */
	public void say(Category category) {
		if (sayCooldown > 0 || getWorld().isClient) return;
		sayNow(LineBank.pick(category, getRandom()));
	}

	/** Сказать громкое заявление и запомнить, чем его опровергнуть (эффект «переобувания»). */
	public void sayClaim() {
		if (sayCooldown > 0 || getWorld().isClient) return;
		LineBank.Pair pair = LineBank.pickPair(getRandom());
		if (pair == null) return;
		sayNow(pair.claim());
		pendingRetort = pair.retort();
		claimedAt = age;
		retortExpiresAt = age + progress.retortWindow(); // база 20 секунд, растёт с навыком «Хитрый ум»
	}

	/** Сказать сразу, игнорируя паузу: выводит в чат игрокам рядом и включает липсинк. */
	public void sayNow(String text) {
		if (!(getWorld() instanceof ServerWorld sw) || text == null) return;
		Text msg = Text.literal("<").append(getName()).append("> ").append(text);
		for (ServerPlayerEntity p : sw.getPlayers(pl -> pl.squaredDistanceTo(this) < 32 * 32)) {
			p.sendMessage(msg);
		}
		speakTicks = MathHelper.clamp(text.length() * 2, 20, 100); // длиннее реплика — дольше шевелится рот
		setSpeaking(true);
		sayCooldown = progress.speechCooldown(); // с навыком «Красноречие» пауза короче
	}

	// ------------------------------------------------------------ драка
	/** Начать настоящую драку с целью. До этого он только болтает и провоцирует. */
	public void startFight(LivingEntity target) {
		inRealFight = true;
		if (target != null) setTarget(target);
		setMoodFor(Mood.AGGRO, 40);
	}

	/** Закончить драку: проигрыш → оправдание, победа → хвастовство. Безопасно вызывать повторно. */
	public void endFight(Outcome outcome) {
		if (!inRealFight) return;
		inRealFight = false;
		fleeing = false;
		setTarget(null);
		getNavigation().stop();
		switch (outcome) {
			case DEFEAT -> { gainXp(25); setMoodFor(Mood.DEFEAT, 100); sayNow(LineBank.pick(Category.EXCUSE, getRandom())); }
			case WIN -> { gainXp(40); setMoodFor(Mood.BOAST, 100); sayNow(LineBank.pick(Category.WIN, getRandom())); }
			default -> { gainXp(5); setMoodFor(Mood.IDLE, 20); }
		}
	}

	@Override
	public boolean damage(DamageSource source, float amount) {
		boolean hurt = super.damage(source, amount);
		if (!hurt || getWorld().isClient) return hurt;

		// Первый удар — «понты» заканчиваются, начинается драка с обидчиком
		if (!inRealFight && source.getAttacker() instanceof LivingEntity attacker) startFight(attacker);

		if (hpLow()) {
			setMoodFor(Mood.PANIC, 40);
		} else {
			setMoodFor(Mood.AGGRO, 40);
		}

		gainXp(2); // каждый пропущенный удар — немного опыта

		// «Переобувание»: если недавно что-то громко заявил — тут же опровергает себя
		if (pendingRetort != null && age - claimedAt >= 20 && age <= retortExpiresAt) {
			sayNow(pendingRetort);
			pendingRetort = null;
			setMoodFor(Mood.PANIC, 60); // брови «домиком»
		} else if (getRandom().nextFloat() < 0.4f) {
			say(Category.HIT_TAKEN);
		}
		return true;
	}

	@Override
	public void onDeath(DamageSource source) {
		super.onDeath(source);
		// Предсмертное оправдание в чат
		if (!getWorld().isClient) sayNow(LineBank.pick(Category.EXCUSE, getRandom()));
	}

	// ------------------------------------------------------------ прогресс и усталость
	public BravadoProgress getProgress() { return progress; }

	/** Выдать опыт; за каждые 50 очков — очко навыка (игрокам рядом показывается в строке над хотбаром). */
	public void gainXp(int amount) {
		if (getWorld().isClient) return;
		if (progress.addXp(amount) > 0 && getWorld() instanceof ServerWorld sw) {
			Text msg = Text.literal("\u2605 ").append(getName()).append(" получает очко навыка!");
			for (ServerPlayerEntity p : sw.getPlayers(pl -> pl.squaredDistanceTo(this) < 32 * 32)) p.sendMessage(msg, true);
		}
	}

	/** Изучить уровень навыка за очко. Вернёт false, если нельзя. */
	public boolean learn(Skill skill) {
		if (!progress.learn(skill)) return false;
		applyAttributes();
		return true;
	}

	/** Переносит значения навыков в атрибуты сущности. */
	public void applyAttributes() {
		var hp = getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
		double oldMax = hp.getBaseValue(), newMax = progress.maxHealth();
		hp.setBaseValue(newMax);
		if (newMax > oldMax) heal((float) (newMax - oldMax)); // «Крепкая шея» сразу добавляет и текущее здоровье
		getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).setBaseValue(progress.attackDamage());
		getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE).setBaseValue(progress.followRange());
		updateSpeed();
	}

	/** Скорость = база × множитель усталости. */
	private void updateSpeed() {
		getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(0.28 * progress.speedFactor());
	}

	/** Раз в тик: копит усталость ног по пройденному пути и сонливость по времени бодрствования. */
	private void tickFatigue() {
		double dx = getX() - lastX, dz = getZ() - lastZ;
		lastX = getX();
		lastZ = getZ();
		double moved = Math.sqrt(dx * dx + dz * dz);
		boolean awake = !isDozing();

		if (awake && moved < 2.0) { // скачки (телепорт, первый тик) не считаем
			progress.legs = Math.min(100f, progress.legs + (float) moved * progress.legsGainPerBlock());
			walkedBlocks += moved;
			if (walkedBlocks >= 100) { // каждые 100 блоков пути — опыт «ходока»
				walkedBlocks -= 100;
				gainXp(10);
			}
		}
		if (awake) {
			if (moved < 0.01 && age % 20 == 0) progress.legs = Math.max(0f, progress.legs - 0.5f); // отдых стоя
			progress.sleep = Math.min(100f, progress.sleep + progress.sleepGainPerTick());
		}

		// Жалобы с «переобуванием»: «ноги гудят, но я могу идти вечно»
		if (progress.legs >= 70f && !tiredWarned) { tiredWarned = true; say(Category.TIRED); }
		else if (progress.legs < 50f) tiredWarned = false;
		if (progress.sleep >= 80f && !sleepyWarned) { sleepyWarned = true; say(Category.SLEEPY); }
		else if (progress.sleep < 60f) sleepyWarned = false;

		if (age % 20 == 0) updateSpeed();
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt) {
		super.writeCustomDataToNbt(nbt);
		NbtCompound c = new NbtCompound();
		progress.writeNbt(c);
		nbt.put("BravadoProgress", c);
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt) {
		super.readCustomDataFromNbt(nbt);
		if (nbt.contains("BravadoProgress")) progress.readNbt(nbt.getCompound("BravadoProgress"));
		applyAttributes();
	}

	/** ПКМ по NPC открывает книгу навыков (сервер шлёт клиенту снимок прогресса). */
	@Override
	public ActionResult interactMob(PlayerEntity player, Hand hand) {
		if (!getWorld().isClient && player instanceof ServerPlayerEntity sp) Net.sendProgress(sp, this, true);
		return ActionResult.success(getWorld().isClient);
	}

	@Override
	public boolean canImmediatelyDespawn(double distanceSquared) {
		return false; // NPC не должен пропадать сам по себе
	}

	@Override
	public void tick() {
		super.tick();
		if (getWorld().isClient) return;

		if (sayCooldown > 0) sayCooldown--;
		// Рот перестаёт двигаться, когда реплика «договорена»
		if (speakTicks > 0 && --speakTicks == 0) setSpeaking(false);

		// Настроение само возвращается к базовому, когда истёк срок и никто его не обновляет
		if (age >= moodUntil && !fleeing) {
			Mood base = inRealFight ? Mood.AGGRO : Mood.IDLE;
			if (getMood() != base) setMood(base);
		}

		// Вне драки медленно лечится, иначе после первого же поражения паниковал бы вечно
		if (!inRealFight && age % 40 == 0) heal(1.0f);

		tickFatigue();
	}
}
