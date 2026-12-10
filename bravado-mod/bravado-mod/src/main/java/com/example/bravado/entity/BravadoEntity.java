package com.example.bravado.entity;

import com.example.bravado.entity.ai.BoastGoal;
import com.example.bravado.entity.ai.FlopFightGoal;
import com.example.bravado.entity.ai.PanicRetreatGoal;
import com.example.bravado.entity.ai.ProvokeGoal;
import com.example.bravado.entity.mood.Mood;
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
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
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

	/** Доля HP, ниже которой начинается паника. */
	public static final float PANIC_HP_FRACTION = 0.3f;

	/** Исход драки. */
	public enum Outcome { DEFEAT, WIN, NEUTRAL }

	// Настроение (id из Mood) — синхронизируется на клиент для рендера лица
	private static final TrackedData<Integer> MOOD =
			DataTracker.registerData(BravadoEntity.class, TrackedDataHandlerRegistry.INTEGER);
	// Сейчас «говорит» — по этому флагу рот открывается и закрывается (липсинк)
	private static final TrackedData<Boolean> SPEAKING =
			DataTracker.registerData(BravadoEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	private boolean inRealFight = false; // началась настоящая драка (до этого — только понты)
	private boolean fleeing = false;     // сейчас убегает (ставит PanicRetreatGoal)

	private int moodUntil;     // до какого тика держится настроение, потом сбрасывается само
	private int speakTicks;    // сколько ещё тиков рот двигается
	private int sayCooldown;   // пауза между репликами, чтобы не спамить чат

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
		goalSelector.add(3, new ProvokeGoal(this));
		goalSelector.add(4, new BoastGoal(this));
		goalSelector.add(5, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
		goalSelector.add(6, new WanderAroundFarGoal(this, 0.8));
		goalSelector.add(7, new LookAroundGoal(this));
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(MOOD, Mood.IDLE.ordinal());
		builder.add(SPEAKING, false);
	}

	// ------------------------------------------------------------ состояние
	public Mood getMood() { return Mood.byId(dataTracker.get(MOOD)); }
	public void setMood(Mood mood) { dataTracker.set(MOOD, mood.ordinal()); }
	public boolean isSpeaking() { return dataTracker.get(SPEAKING); }
	public void setSpeaking(boolean v) { dataTracker.set(SPEAKING, v); }
	public boolean isInRealFight() { return inRealFight; }
	public boolean isFleeing() { return fleeing; }
	public void setFleeing(boolean v) { fleeing = v; }

	/** Здоровья мало — пора паниковать. */
	public boolean hpLow() { return getHealth() < getMaxHealth() * PANIC_HP_FRACTION; }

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
		retortExpiresAt = age + 400; // 20 секунд на то, чтобы получить по лицу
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
		sayCooldown = 40;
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
			case DEFEAT -> { setMoodFor(Mood.DEFEAT, 100); sayNow(LineBank.pick(Category.EXCUSE, getRandom())); }
			case WIN -> { setMoodFor(Mood.BOAST, 100); sayNow(LineBank.pick(Category.WIN, getRandom())); }
			default -> setMoodFor(Mood.IDLE, 20);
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
	}
}
