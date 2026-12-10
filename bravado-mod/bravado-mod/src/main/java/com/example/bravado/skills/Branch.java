package com.example.bravado.skills;

/** Три ветки дерева навыков. */
public enum Branch {
	FIGHT,      // Борьба
	MIND,       // Ум
	ENDURANCE;  // Выносливость: долгая ходьба и потребность во сне

	public String key() { return "branch.bravado." + name().toLowerCase(); }
}
