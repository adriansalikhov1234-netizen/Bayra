package com.example.bravado.client.gui;

import com.example.bravado.BravadoMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import java.util.Random;

/**
 * Космос, нарисованный кодом (ни одной внешней текстуры):
 *  - туманности генерируются шумом в маленькую текстуру при открытии экрана;
 *  - три слоя звёзд с мерцанием и разным параллаксом от движения мыши;
 *  - редкие метеоры.
 */
public class SpaceBackground implements AutoCloseable {
	private static final int N = 128; // размер текстуры туманности
	private static final Identifier TEX_ID = Identifier.of(BravadoMod.MOD_ID, "dynamic/space_nebula");

	/** Сила параллакса и скорость дрейфа по слоям: дальний слой почти не двигается. */
	private static final float[] PARALLAX = {4f, 9f, 18f};
	private static final float[] DRIFT = {1.5f, 3f, 6f};

	private record Star(float nx, float ny, int size, float bright, float phase, int tint, int layer) {}

	private final Star[] stars;
	private boolean textureReady;
	private long meteorStart = -10000, nextMeteor;
	private float mx0, my0, mvx, mvy;
	private final Random rnd = new Random();

	public SpaceBackground() {
		Random r = new Random(1337);
		stars = new Star[90];
		for (int i = 0; i < stars.length; i++) {
			int layer = i < 45 ? 0 : (i < 72 ? 1 : 2);
			stars[i] = new Star(r.nextFloat(), r.nextFloat(), layer == 2 ? 2 : 1,
					0.45f + r.nextFloat() * 0.55f, r.nextFloat() * 6.28f, r.nextInt(3), layer);
		}
		generateNebula();
	}

	// ---------------------------------------------------------------- туманность (шум → текстура)
	private void generateNebula() {
		try {
			NativeImage img = new NativeImage(NativeImage.Format.RGBA, N, N, false);
			for (int y = 0; y < N; y++) {
				for (int x = 0; x < N; x++) {
					float a = weight(fbm(x * 0.035f, y * 0.035f, 1), 0.42f, 2.4f);  // фиолетовая
					float b = weight(fbm(x * 0.03f + 40, y * 0.03f + 9, 2), 0.45f, 2.2f); // сине-голубая
					float c = weight(fbm(x * 0.05f + 13, y * 0.05f + 70, 3), 0.55f, 2.6f); // розовая, мелкая
					int r = (int) MathHelper.clamp(4 + 120 * a + 25 * b + 190 * c, 0, 255);
					int g = (int) MathHelper.clamp(5 + 35 * a + 95 * b + 55 * c, 0, 255);
					int bl = (int) MathHelper.clamp(16 + 165 * a + 185 * b + 120 * c, 0, 255);
					img.setColor(x, y, 0xFF000000 | (bl << 16) | (g << 8) | r); // формат ABGR
				}
			}
			NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
			tex.setFilter(true, false); // плавное растяжение — туман выглядит мягко
			MinecraftClient.getInstance().getTextureManager().registerTexture(TEX_ID, tex);
			textureReady = true;
		} catch (Throwable t) {
			BravadoMod.LOGGER.warn("Не удалось создать текстуру туманности, будет простой фон", t);
		}
	}

	private static float weight(float v, float threshold, float gain) {
		return (float) Math.pow(Math.max(0f, v - threshold) * gain, 1.3);
	}

	private static float hash(int x, int y, int seed) {
		int h = x * 374761393 + y * 668265263 + seed * 1442695041;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 65535f;
	}

	private static float vnoise(float x, float y, int seed) {
		int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
		float fx = x - xi, fy = y - yi;
		float sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
		float a = hash(xi, yi, seed), b = hash(xi + 1, yi, seed);
		float c = hash(xi, yi + 1, seed), d = hash(xi + 1, yi + 1, seed);
		return MathHelper.lerp(sy, MathHelper.lerp(sx, a, b), MathHelper.lerp(sx, c, d));
	}

	private static float fbm(float x, float y, int seed) {
		float sum = 0, amp = 0.5f;
		for (int i = 0; i < 4; i++) {
			sum += vnoise(x, y, seed + i) * amp;
			x *= 2f; y *= 2f; amp *= 0.5f;
		}
		return sum;
	}

	// ---------------------------------------------------------------- отрисовка
	/** Рисует космос в прямоугольнике; вызывать внутри scissor, чтобы обрезать лишнее. */
	public void render(DrawContext ctx, int x1, int y1, int x2, int y2, int mouseX, int mouseY, long nowMs) {
		int w = x2 - x1, h = y2 - y1;
		double time = nowMs / 1000.0;
		float mxN = MathHelper.clamp((mouseX - (x1 + x2) / 2f) / w, -0.5f, 0.5f);
		float myN = MathHelper.clamp((mouseY - (y1 + y2) / 2f) / h, -0.5f, 0.5f);

		// Тёмный фон на случай отсутствия текстуры + сама туманность с лёгким параллаксом
		ctx.fillGradient(x1, y1, x2, y2, 0xFF05061A, 0xFF0A0420);
		if (textureReady) {
			int nw = (int) (w * 1.35f), nh = (int) (h * 1.35f);
			int nx = x1 - (nw - w) / 2 - (int) (mxN * 16) + (int) (Math.sin(time * 0.05) * 8);
			int ny = y1 - (nh - h) / 2 - (int) (myN * 16) + (int) (Math.cos(time * 0.04) * 6);
			ctx.drawTexture(TEX_ID, nx, ny, nw, nh, 0f, 0f, N, N, N, N);
		}

		// Звёзды: каждая слоем сдвигается мышью и медленно дрейфует, края «зациклены»
		for (Star s : stars) {
			float k = PARALLAX[s.layer];
			float px = wrap(s.nx * w + (float) (time * DRIFT[s.layer]) - mxN * k * 2f, w);
			float py = wrap(s.ny * h - myN * k * 2f, h);
			float tw = 0.65f + 0.35f * (float) Math.sin(time * (1.0 + s.layer) + s.phase); // мерцание
			int a = (int) (255 * MathHelper.clamp(s.bright * tw, 0f, 1f));
			int rgb = switch (s.tint) { case 0 -> 0xCFE0FF; case 1 -> 0xFFF1C8; default -> 0xFFD0E8; };
			int sx = x1 + (int) px, sy = y1 + (int) py;
			ctx.fill(sx, sy, sx + s.size, sy + s.size, (a << 24) | rgb);
			if (s.size == 2) { // у ярких звёзд — тонкие лучи
				int ga = a / 3;
				ctx.fill(sx - 2, sy, sx + 4, sy + 1, (ga << 24) | rgb);
				ctx.fill(sx, sy - 2, sx + 1, sy + 4, (ga << 24) | rgb);
			}
		}

		renderMeteor(ctx, x1, y1, w, h, nowMs);
	}

	private static float wrap(float v, int size) {
		return ((v % size) + size) % size;
	}

	/** Редкий метеор: каждые 5–11 секунд короткий росчерк по диагонали. */
	private void renderMeteor(DrawContext ctx, int x1, int y1, int w, int h, long now) {
		if (now >= nextMeteor) {
			meteorStart = now;
			nextMeteor = now + 5000 + rnd.nextInt(6000);
			mx0 = w * (0.35f + rnd.nextFloat() * 0.65f);
			my0 = -4;
			mvx = -(90f + rnd.nextFloat() * 60f);
			mvy = 70f + rnd.nextFloat() * 40f;
		}
		float age = (now - meteorStart) / 1000f;
		if (age < 0 || age > 0.8f) return;
		for (int i = 0; i < 10; i++) { // голова и затухающий хвост
			float t = age - i * 0.018f;
			if (t < 0) continue;
			int px = x1 + (int) (mx0 + mvx * t), py = y1 + (int) (my0 + mvy * t);
			int a = (int) (230 * (1f - i / 10f) * (1f - age / 0.8f));
			ctx.fill(px, py, px + 2, py + 1, (a << 24) | 0xFFFFFF);
		}
	}

	@Override
	public void close() {
		MinecraftClient.getInstance().getTextureManager().destroyTexture(TEX_ID);
		textureReady = false;
	}
}
