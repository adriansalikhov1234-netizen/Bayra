package com.example.bravado.client.gui;

import com.example.bravado.net.LearnPayload;
import com.example.bravado.net.ProgressPayload;
import com.example.bravado.skills.Branch;
import com.example.bravado.skills.BravadoProgress;
import com.example.bravado.skills.Skill;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Книга навыков, целиком нарисованная кодом (без текстур):
 *  1) закрытая книга по центру экрана → обложка «распахивается» (сжатие по ширине имитирует поворот);
 *  2) когда книга раскрыта, на разворот плавно проявляется окно с космосом;
 *  3) в космосе — три созвездия-ветки: узлы-звёзды соединены линиями, клик покупает навык.
 */
public class SkillBookScreen extends Screen {

	// Палитра книги
	private static final int COVER = 0xFF4A2A18, COVER_DARK = 0xFF2E1A0E, SPINE = 0xFF1E1109;
	private static final int PAGE = 0xFFE8D6A8, GOLD = 0xFFE6B84A, GOLD_DIM = 0xFF8A6A2A;
	// Тайминги анимации, мс
	private static final long OPEN_DELAY = 150, OPEN_TIME = 900, CONTENT_FADE = 400;

	private final int entityId;
	private BravadoProgress progress;
	private final long startMs = Util.getMeasuringTimeMs();
	private long lastFrameMs;

	private SpaceBackground space;
	private final Map<Skill, int[]> nodePos = new EnumMap<>(Skill.class); // центры узлов (для искр и наведения)
	private final EnumSet<Skill> burst = EnumSet.noneOf(Skill.class);     // у каких узлов запустить искры
	private final List<Spark> sparks = new ArrayList<>();
	private final Random rnd = new Random();
	private Skill hovered;
	private boolean contentReady;

	private static final class Spark {
		float x, y, vx, vy, life;
	}

	public SkillBookScreen(int entityId, BravadoProgress progress) {
		super(Text.translatable("gui.bravado.skills"));
		this.entityId = entityId;
		this.progress = progress;
	}

	// ---------------------------------------------------------------- жизненный цикл
	@Override
	protected void init() {
		if (space == null) {
			space = new SpaceBackground();
			client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0f));
		}
	}

	@Override
	public void removed() {
		if (space != null) { space.close(); space = null; }
	}

	@Override
	public boolean shouldPause() { return false; } // мир не останавливается

	/** Свой фон рисуется в render, ванильное размытие не нужно. */
	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

	/** Вызывается из сетевого обработчика. Открывает экран или обновляет уже открытый. */
	public static void handle(MinecraftClient client, ProgressPayload p) {
		BravadoProgress np = p.toProgress();
		if (client.currentScreen instanceof SkillBookScreen s && s.entityId == p.entityId()) {
			s.update(np);
		} else if (p.open()) {
			client.setScreen(new SkillBookScreen(p.entityId(), np));
		}
	}

	private void update(BravadoProgress np) {
		for (Skill s : Skill.values()) if (np.level(s) > progress.level(s)) burst.add(s); // искры у изученных узлов
		progress = np;
	}

	// ---------------------------------------------------------------- ввод
	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0 && contentReady && hovered != null && progress.canLearn(hovered)) {
			ClientPlayNetworking.send(new LearnPayload(entityId, hovered.ordinal()));
			client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	// ---------------------------------------------------------------- отрисовка
	@Override
	public void render(DrawContext ctx, int mx, int my, float delta) {
		long now = Util.getMeasuringTimeMs();
		float dt = lastFrameMs == 0 ? 0.016f : Math.min(0.1f, (now - lastFrameMs) / 1000f);
		lastFrameMs = now;

		ctx.fillGradient(0, 0, width, height, 0xB0050510, 0xD0000008); // затемнение мира за книгой

		int cx = width / 2, cy = height / 2;
		int hw = Math.min((int) (width * 0.44f), 240);   // ширина одной страницы
		int h = Math.min((int) (height * 0.84f), 250);   // высота книги
		int top = cy - h / 2;

		float t = MathHelper.clamp((now - startMs - OPEN_DELAY) / (float) OPEN_TIME, 0f, 1f);
		float f = t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; // ease in-out cubic
		drawBook(ctx, cx, top, hw, h, f);

		contentReady = false;
		hovered = null;
		if (t >= 1f) {
			float ct = MathHelper.clamp((now - startMs - OPEN_DELAY - OPEN_TIME) / (float) CONTENT_FADE, 0f, 1f);
			drawContent(ctx, cx, top, hw, h, mx, my, ct, dt, now);
			contentReady = ct >= 0.9f;
			if (!contentReady) hovered = null;
		}
	}

	// ---------------------------------------------------------------- книга
	/**
	 * Книга как набор прямоугольников. f=0 — закрыта (обложка по центру экрана), f=1 — раскрыта.
	 * Обложка «поворачивается» вокруг корешка на угол a = π·f: её проекция сжимается по ширине в cos(a).
	 * Пока a < 90° видна внешняя сторона обложки (справа), после — внутренняя сторона (слева, как страница).
	 */
	private void drawBook(DrawContext ctx, int cx, int top, int hw, int h, float f) {
		double a = Math.PI * f, cosA = Math.cos(a), sinA = Math.sin(a);
		int spine = (int) (cx - (hw / 2.0) * (1 - f)); // корешок едет к центру, пока книга раскрывается
		int B = 6;                                     // толщина обложки
		int leftW = (int) (hw * Math.max(0, -cosA));   // ширина левой страницы по мере раскрытия

		ctx.fill(spine - leftW - B + 7, top - B + 9, spine + hw + B + 7, top + h + B + 9, 0x66000000); // тень

		ctx.fill(spine - 3, top - B, spine + hw + B, top + h + B, COVER_DARK); // задняя обложка
		ctx.fill(spine, top, spine + hw, top + h, PAGE);                       // правые страницы
		for (int i = 0; i < 4; i++) { // торец стопки страниц
			ctx.fill(spine + hw - 2 - i * 2, top + 3 + i, spine + hw - 1 - i * 2, top + h - 3 - i, 0x33000000);
		}
		for (int i = 0; i < 12; i++) { // тень сгиба у корешка
			ctx.fill(spine + i, top, spine + i + 1, top + h, (12 - i) * 4 << 24);
		}

		if (leftW > 0) { // левая сторона разворота
			ctx.fill(spine - leftW - B, top - B, spine + 3, top + h + B, COVER_DARK);
			ctx.fill(spine - leftW, top, spine, top + h, PAGE);
			for (int i = 0; i < 12; i++) ctx.fill(spine - 1 - i, top, spine - i, top + h, (12 - i) * 4 << 24);
		}

		if (cosA > 0.01) { // внешняя сторона обложки, сжатая по ширине
			var m = ctx.getMatrices();
			m.push();
			m.translate(spine, 0, 0);
			m.scale((float) cosA, 1f, 1f);
			int ext = (int) (sinA * 5); // свободный край «ближе к зрителю» — чуть выше и ниже
			ctx.fill(0, top - B - ext, hw + B, top + h + B + ext, shade(COVER, (float) (1 - 0.35 * sinA)));
			ctx.drawBorder(8, top + 2, hw - 10, h - 4, GOLD);
			ctx.drawBorder(11, top + 5, hw - 16, h - 10, GOLD_DIM);
			int ex = hw / 2 + 2, ey = top + h / 2 - 14;
			diamond(ctx, ex, ey, 22, GOLD);        // эмблема-звезда
			diamond(ctx, ex, ey, 15, COVER);
			diamond(ctx, ex, ey, 9, GOLD);
			diamond(ctx, ex, ey, 3, COVER_DARK);
			ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.bravado.cover"), ex, top + h / 2 + 20, GOLD);
			m.pop();
		}
		ctx.fill(spine - 3, top - B, spine + 2, top + h + B, SPINE); // корешок
	}

	// ---------------------------------------------------------------- содержимое раскрытой книги
	private void drawContent(DrawContext ctx, int cx, int top, int hw, int h, int mx, int my, float ct, float dt, long now) {
		int px1 = cx - hw + 10, py1 = top + 10, px2 = cx + hw - 10, py2 = top + h - 10;
		int pw = px2 - px1, ph = py2 - py1;

		ctx.enableScissor(px1, py1, px2, py2); // всё внутри окна обрезается по рамке
		space.render(ctx, px1, py1, px2, py2, mx, my, now);
		for (int i = 0; i < 10; i++) { // тень «корешка» посередине окна
			ctx.fill(cx - i, py1, cx - i + 1, py2, (10 - i) * 5 << 24);
			ctx.fill(cx + i, py1, cx + i + 1, py2, (10 - i) * 5 << 24);
		}
		drawTree(ctx, px1, py1, pw, ph, mx, my, now);
		drawSparks(ctx, dt);
		ctx.disableScissor();

		ctx.drawBorder(px1 - 1, py1 - 1, pw + 2, ph + 2, GOLD_DIM);
		// Заголовок и подвал поверх космоса
		ctx.drawCenteredTextWithShadow(textRenderer, this.title, cx, py1 + 5, GOLD);
		drawFooter(ctx, px1, py2, pw);

		if (ct < 1f) { // плавное проявление окна из цвета страницы
			ctx.fill(px1 - 1, py1 - 1, px2 + 1, py2 + 1, ((int) ((1 - ct) * 255) << 24) | (PAGE & 0xFFFFFF));
		}

		if (hovered != null && ct >= 0.9f) ctx.drawTooltip(textRenderer, tooltip(hovered), mx, my);
	}

	/** Три созвездия: ветка = столбец; узел = звезда; линии идут от родителя к потомку. */
	private void drawTree(DrawContext ctx, int px, int py, int pw, int ph, int mx, int my, long now) {
		int regionW = pw / 3;
		int treeTop = py + 52;
		int rowGap = Math.max(34, Math.min(54, (ph - 52 - 40) / 3));
		nodePos.clear();

		for (Skill s : Skill.values()) { // 1) считаем позиции
			int maxCol = s.branch() == Branch.ENDURANCE ? 2 : 1;
			int colGap = Math.min(46, (regionW - 34) / Math.max(1, maxCol));
			int x = px + regionW * s.branch().ordinal() + regionW / 2 + Math.round((s.col() - maxCol / 2f) * colGap);
			nodePos.put(s, new int[]{x, treeTop + s.row() * rowGap});
		}

		for (Branch b : Branch.values()) { // заголовки веток и разделители
			int rx = px + regionW * b.ordinal();
			ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable(b.key()), rx + regionW / 2, py + 22, branchColor(b));
			if (b.ordinal() > 0) ctx.fill(rx, py + 20, rx + 1, py + ph - 30, 0x22FFFFFF);
		}

		for (Skill s : Skill.values()) { // 2) линии созвездий (под узлами)
			if (s.parent() == null) continue;
			int[] a = nodePos.get(s.parent()), c = nodePos.get(s);
			boolean lit = progress.level(s) > 0;
			line(ctx, a[0], a[1], c[0], c[1], lit ? withAlpha(branchColor(s.branch()), 200) : 0x44FFFFFF);
		}

		double pulse = 0.5 + 0.5 * Math.sin(now / 300.0);
		for (Skill s : Skill.values()) { // 3) узлы
			int[] p = nodePos.get(s);
			int x = p[0], y = p[1];
			int lvl = progress.level(s);
			boolean locked = s.parent() != null && progress.level(s.parent()) < 1;
			boolean can = progress.canLearn(s);
			boolean maxed = lvl >= s.maxLevel();
			int col = maxed ? GOLD : branchColor(s.branch());

			if (!locked) { // ореол: пульсирует у узлов, которые можно изучить
				int ga = can ? (int) (40 + 40 * pulse) : (lvl > 0 ? 38 : 16);
				diamond(ctx, x, y, 13, withAlpha(col, ga / 2));
				diamond(ctx, x, y, 10, withAlpha(col, ga));
			}
			diamond(ctx, x, y, 7, locked ? 0xFF3A3F55 : (lvl > 0 ? col : shade(col, 0.45f)));
			if (!locked) diamond(ctx, x, y, 3, lvl > 0 ? 0xFFFFFFFF : shade(col, 0.8f));

			int pipW = s.maxLevel() * 5 - 2, pipX = x - pipW / 2; // точки уровня под звездой
			for (int i = 0; i < s.maxLevel(); i++) {
				ctx.fill(pipX + i * 5, y + 11, pipX + i * 5 + 3, y + 14, i < lvl ? col : 0x55FFFFFF);
			}
			ctx.drawCenteredTextWithShadow(textRenderer, Text.translatable(s.key()), x, y + 16,
					locked ? 0xFF6B7088 : 0xFFE8ECFF);

			if (Math.abs(mx - x) + Math.abs(my - y) <= 11 && my > py && my < py + ph) hovered = s;
		}

		// Искры после покупки навыка
		for (Skill s : burst) {
			int[] p = nodePos.get(s);
			if (p == null) continue;
			for (int i = 0; i < 22; i++) {
				Spark k = new Spark();
				k.x = p[0]; k.y = p[1];
				double ang = rnd.nextDouble() * Math.PI * 2, spd = 20 + rnd.nextDouble() * 50;
				k.vx = (float) (Math.cos(ang) * spd); k.vy = (float) (Math.sin(ang) * spd - 10);
				k.life = 0.6f + rnd.nextFloat() * 0.6f;
				sparks.add(k);
			}
		}
		burst.clear();
	}

	private void drawSparks(DrawContext ctx, float dt) {
		for (int i = sparks.size() - 1; i >= 0; i--) {
			Spark k = sparks.get(i);
			k.life -= dt;
			if (k.life <= 0) { sparks.remove(i); continue; }
			k.x += k.vx * dt; k.y += k.vy * dt; k.vy += 30 * dt; // небольшая «гравитация»
			int a = (int) (255 * Math.min(1f, k.life * 1.5f));
			ctx.fill((int) k.x, (int) k.y, (int) k.x + 2, (int) k.y + 2, (a << 24) | 0xFFE6B84A);
		}
	}

	private void drawFooter(DrawContext ctx, int px, int py2, int pw) {
		int y = py2 - 22;
		ctx.fill(px, y - 4, px + pw, py2, 0x99000010); // подложка для читаемости поверх звёзд
		ctx.drawTextWithShadow(textRenderer, Text.translatable("gui.bravado.points", progress.getPoints()), px + 8, y, GOLD);
		// Полоса опыта до следующего очка
		int bx = px + 8, by = y + 11, bw = pw / 3;
		ctx.fill(bx, by, bx + bw, by + 4, 0xFF1A1D33);
		int fill = bw * progress.getXp() / BravadoProgress.XP_PER_POINT;
		ctx.fill(bx, by, bx + fill, by + 4, 0xFF59C8FF);
		ctx.drawTextWithShadow(textRenderer,
				Text.translatable("gui.bravado.xp", progress.getXp(), BravadoProgress.XP_PER_POINT), bx + bw + 6, y + 8, 0xFFB8C4E8);
		// Усталость справа
		Text fat = Text.translatable("gui.bravado.fatigue", Math.round(progress.legs), Math.round(progress.sleep));
		ctx.drawTextWithShadow(textRenderer, fat, px + pw - 8 - textRenderer.getWidth(fat), y, 0xFFB8C4E8);
	}

	private List<Text> tooltip(Skill s) {
		int lvl = progress.level(s);
		boolean locked = s.parent() != null && progress.level(s.parent()) < 1;
		List<Text> t = new ArrayList<>();
		t.add(Text.translatable(s.key()).formatted(Formatting.GOLD));
		t.add(Text.translatable(s.descKey()).formatted(Formatting.GRAY));
		t.add(Text.translatable("gui.bravado.level", lvl, s.maxLevel()).formatted(Formatting.WHITE));
		if (locked) t.add(Text.translatable("gui.bravado.need_parent", Text.translatable(s.parent().key())).formatted(Formatting.RED));
		else if (lvl >= s.maxLevel()) t.add(Text.translatable("gui.bravado.maxed").formatted(Formatting.YELLOW));
		else if (progress.canLearn(s)) t.add(Text.translatable("gui.bravado.click_learn").formatted(Formatting.GREEN));
		else t.add(Text.translatable("gui.bravado.no_points").formatted(Formatting.RED));
		return t;
	}

	// ---------------------------------------------------------------- мелкие помощники рисования
	private static int branchColor(Branch b) {
		return switch (b) { case FIGHT -> 0xFFFF7A5C; case MIND -> 0xFF6DB8FF; case ENDURANCE -> 0xFF7DFFB4; };
	}

	private static int withAlpha(int rgb, int a) { return (MathHelper.clamp(a, 0, 255) << 24) | (rgb & 0xFFFFFF); }

	private static int shade(int argb, float k) {
		int r = (int) (((argb >> 16) & 255) * k), g = (int) (((argb >> 8) & 255) * k), b = (int) ((argb & 255) * k);
		return 0xFF000000 | (MathHelper.clamp(r, 0, 255) << 16) | (MathHelper.clamp(g, 0, 255) << 8) | MathHelper.clamp(b, 0, 255);
	}

	/** Ромб (звезда) радиусом r из горизонтальных полос. */
	private static void diamond(DrawContext c, int x, int y, int r, int color) {
		for (int dy = -r; dy <= r; dy++) {
			int half = r - Math.abs(dy);
			c.fill(x - half, y + dy, x + half + 1, y + dy + 1, color);
		}
	}

	/** Линия попиксельно (достаточно для нескольких линий созвездий). */
	private static void line(DrawContext c, int x1, int y1, int x2, int y2, int color) {
		int dx = x2 - x1, dy = y2 - y1, n = Math.max(Math.abs(dx), Math.abs(dy));
		for (int i = 0; i <= n; i++) {
			int x = x1 + dx * i / Math.max(1, n), y = y1 + dy * i / Math.max(1, n);
			c.fill(x, y, x + 1, y + 1, color);
		}
	}
}
