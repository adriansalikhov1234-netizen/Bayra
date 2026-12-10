package com.example.bravado.skills;

/**
 * Все навыки. Родитель должен быть объявлен раньше потомка.
 * col/row — позиция узла внутри своей ветки (понадобится GUI).
 * Навык нельзя изучать, пока родитель не изучен хотя бы на 1 уровень.
 */
public enum Skill {
	// --- Борьба
	WARMUP(Branch.FIGHT, 3, null, 0, 0),        // +урон
	AIM(Branch.FIGHT, 3, WARMUP, 0, 1),         // меньше промахов
	NECK(Branch.FIGHT, 3, WARMUP, 1, 1),        // +здоровье
	COURAGE(Branch.FIGHT, 3, AIM, 0, 2),        // паника начинается позже
	// --- Ум
	SHARP_EYE(Branch.MIND, 3, null, 0, 0),      // дальность обзора
	CUNNING(Branch.MIND, 3, SHARP_EYE, 0, 1),   // «переобувание» работает дольше
	TACTICIAN(Branch.MIND, 3, SHARP_EYE, 1, 1), // быстрее отступает
	ELOQUENCE(Branch.MIND, 3, CUNNING, 0, 2),   // чаще говорит
	// --- Выносливость: долгая ходьба
	WALKER(Branch.ENDURANCE, 3, null, 0, 0),    // ноги устают медленнее
	MARATHON(Branch.ENDURANCE, 3, WALKER, 0, 1),// усталость ног замедляет меньше
	IRON_LEGS(Branch.ENDURANCE, 2, MARATHON, 0, 2), // любая усталость замедляет меньше
	// --- Выносливость: потребность во сне
	NIGHT_OWL(Branch.ENDURANCE, 3, null, 2, 0), // реже хочет спать
	LIGHT_SLEEP(Branch.ENDURANCE, 3, NIGHT_OWL, 2, 1); // короче дремлет

	private final Branch branch;
	private final int maxLevel;
	private final Skill parent;
	private final int col, row;

	Skill(Branch branch, int maxLevel, Skill parent, int col, int row) {
		this.branch = branch; this.maxLevel = maxLevel; this.parent = parent; this.col = col; this.row = row;
	}

	public Branch branch() { return branch; }
	public int maxLevel() { return maxLevel; }
	public Skill parent() { return parent; }
	public int col() { return col; }
	public int row() { return row; }
	public String key() { return "skill.bravado." + name().toLowerCase(); }
	public String descKey() { return key() + ".desc"; }
}
