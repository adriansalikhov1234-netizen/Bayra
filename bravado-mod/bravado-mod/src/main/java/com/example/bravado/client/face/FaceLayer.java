package com.example.bravado.client.face;

import com.example.bravado.BravadoMod;
import com.example.bravado.entity.BravadoEntity;
import com.example.bravado.entity.mood.Mood;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Слой лица: после отрисовки головы рисует поверх неё плоские квады
 * (глаза, брови, рот) из атласа face_parts.png.
 *
 * Система координат: 1 пиксель лица = 1 пиксель скина. Лицо — область 8x8 (fx, fy = 0..7),
 * что соответствует пикселям скина (8..15, 8..15).
 */
public class FaceLayer extends FeatureRenderer<BravadoEntity, PlayerEntityModel<BravadoEntity>> {

	private static final Identifier ATLAS =
			Identifier.of(BravadoMod.MOD_ID, "textures/entity/face_parts.png");
	private static final float ATLAS_W = 32f, ATLAS_H = 16f;

	/**
	 * Если лицо отражено по горизонтали (брови «не в ту сторону», взгляд зеркальный) —
	 * переключите этот флаг. Проверьте один раз в игре командой /bravado mood aggro.
	 */
	private static final boolean MIRROR_X = false;

	// Индексы ячеек атласа (колонка x в пикселях атласа)
	private static final int[] BROW_X = {0, 4, 8, 12};        // 0 ровная, 1 поднятая, 2 хмурая, 3 «домик»
	private static final int[] MOUTH_X = {0, 5, 10, 15, 20, 25}; // 0 закрыт, 1 ухмылка, 2 полуоткрыт, 3 открыт, 4 крик, 5 дрожь

	// Слабое смещение по глубине, чтобы слои не мерцали друг с другом (в пикселях модели)
	private static final float Z_EYE = 0.02f, Z_PUPIL = 0.04f, Z_MOUTH = 0.05f, Z_LID = 0.06f, Z_BROW = 0.08f;

	/** Состояние лица на каждую сущность; WeakHashMap, чтобы удалённые сущности не копились. */
	private final Map<BravadoEntity, FaceState> states = new WeakHashMap<>();

	public FaceLayer(FeatureRendererContext<BravadoEntity, PlayerEntityModel<BravadoEntity>> context) {
		super(context);
	}

	@Override
	public void render(MatrixStack matrices, VertexConsumerProvider vcp, int light, BravadoEntity e,
					   float limbAngle, float limbDistance, float tickDelta,
					   float animationProgress, float headYaw, float headPitch) {
		if (e.isInvisible()) return;

		FaceState st = states.computeIfAbsent(e, k -> new FaceState());
		float time = e.age + tickDelta;

		// 1) Куда смотреть: на ближайшего игрока (угол относительно текущего поворота головы)
		float tx = 0f, ty = 0f;
		PlayerEntity p = e.getWorld().getClosestPlayer(e, 16.0);
		if (p != null) {
			double dx = p.getX() - e.getX(), dz = p.getZ() - e.getZ();
			double dy = p.getEyeY() - e.getEyeY();
			float yawTo = (float) (MathHelper.atan2(dz, dx) * 57.29578) - 90f;
			float pitchTo = (float) -(MathHelper.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 57.29578);
			float relYaw = MathHelper.wrapDegrees(yawTo - e.getHeadYaw());
			float relPitch = MathHelper.wrapDegrees(pitchTo - e.getPitch(tickDelta));
			// Поворот к цели вправо у NPC = смещение зрачков влево на текстуре, поэтому минус
			tx = MathHelper.clamp(-relYaw / 30f, -1f, 1f);
			ty = MathHelper.clamp(relPitch / 30f, -1f, 1f);
		}
		st.update(time, tx, ty);

		Mood mood = e.getMood();
		boolean scared = mood == Mood.PANIC || e.hurtTime > 0; // широкие глаза при испуге/уроне

		// 2) Рисуем в системе координат головы (с учётом её поворота)
		VertexConsumer vc = vcp.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
		int overlay = LivingEntityRenderer.getOverlay(e, 0f); // красная вспышка при ударе, как у всей модели
		matrices.push();
		getContextModel().head.rotate(matrices);
		MatrixStack.Entry entry = matrices.peek();

		drawEyes(vc, entry, light, overlay, st, time, scared, e.isDozing());
		drawBrows(vc, entry, light, overlay, mood);
		drawMouth(vc, entry, light, overlay, e, mood, time);

		matrices.pop();
	}

	// ---------------------------------------------------------------- глаза
	private void drawEyes(VertexConsumer vc, MatrixStack.Entry en, int light, int ov,
						  FaceState st, float time, boolean scared, boolean dozing) {
		boolean blink = !scared && (dozing || st.isBlinking(time)); // при дремоте веки закрыты постоянно
		for (int side = 0; side < 2; side++) {
			float ex = side == 0 ? 1f : 5f; // левый край глаза в пикселях лица
			if (scared) {
				// Широкий белок 2x2 и маленький зрачок (сужение зрачка при испуге)
				quad(vc, en, light, ov, ex, 3f, 2f, 2f, 5, 0, 7, 2, false, Z_EYE);
				quad(vc, en, light, ov, ex + 0.5f + st.gazeX * 0.5f, 3.5f + st.gazeY * 0.25f, 1f, 1f, 7, 0, 8, 1, false, Z_PUPIL);
			} else {
				quad(vc, en, light, ov, ex, 4f, 2f, 1f, 0, 0, 2, 1, false, Z_EYE);
				// Зрачок скользит внутри белка на ±0.5 пикселя
				quad(vc, en, light, ov, ex + 0.5f + st.gazeX * 0.5f, 4f + st.gazeY * 0.25f, 1f, 1f, 2, 0, 3, 1, false, Z_PUPIL);
				if (blink) quad(vc, en, light, ov, ex, 4f, 2f, 1f, 3, 0, 5, 1, false, Z_LID); // веко цвета кожи
			}
		}
	}

	// ---------------------------------------------------------------- брови
	private void drawBrows(VertexConsumer vc, MatrixStack.Entry en, int light, int ov, Mood mood) {
		int left, right;
		switch (mood) {
			case BOAST -> { left = 1; right = 0; }       // одна бровь вверх — пафос
			case AGGRO -> { left = 2; right = 2; }       // нахмурены к переносице
			case PANIC, DEFEAT -> { left = 3; right = 3; } // «домиком»
			default -> { left = 0; right = 0; }
		}
		// Левая бровь (на экране) в fx=1..3, правая — зеркало в fx=4..6
		quad(vc, en, light, ov, 1f, 2f, 3f, 2f, BROW_X[left], 2, BROW_X[left] + 3, 4, false, Z_BROW);
		quad(vc, en, light, ov, 4f, 2f, 3f, 2f, BROW_X[right], 2, BROW_X[right] + 3, 4, true, Z_BROW);
	}

	// ---------------------------------------------------------------- рот
	private void drawMouth(VertexConsumer vc, MatrixStack.Entry en, int light, int ov,
						   BravadoEntity e, Mood mood, float time) {
		int cell;
		if (e.isSpeaking()) {
			// Липсинк: две несоизмеримые синусоиды дают нерегулярный «речевой» ритм
			float s = MathHelper.sin(time * 1.1f) + MathHelper.sin(time * 2.3f + 1f);
			int open = s > 0.8f ? 2 : (s > -0.2f ? 1 : 0); // 2 — широко, 1 — полуоткрыт, 0 — закрыт
			cell = switch (open) {
				case 2 -> mood == Mood.AGGRO ? 4 : (mood == Mood.PANIC || mood == Mood.DEFEAT ? 5 : 3);
				case 1 -> 2;
				default -> mood == Mood.BOAST ? 1 : 0;
			};
		} else {
			cell = switch (mood) {
				case BOAST -> 1;                       // самоуверенная ухмылка
				case AGGRO -> e.handSwinging ? 4 : 0;  // крик в момент удара
				case PANIC, DEFEAT -> 5;               // дрожащий рот
				default -> 0;
			};
		}
		// Дрожь рта при панике/поражении: смещение до 0.12 пикселя
		float jitter = (mood == Mood.PANIC || mood == Mood.DEFEAT) ? MathHelper.sin(time * 3f) * 0.12f : 0f;
		quad(vc, en, light, ov, 2f, 6f + jitter, 4f, 2f, MOUTH_X[cell], 6, MOUTH_X[cell] + 4, 8, false, Z_MOUTH);
	}

	// ---------------------------------------------------------------- один квад на лице
	/**
	 * @param fx,fy левый верхний угол в пикселях лица (0..8)
	 * @param w,h размер в пикселях лица
	 * @param u0,v0,u1,v1 область атласа в пикселях атласа
	 * @param flipU отразить по горизонтали (для правой брови)
	 * @param z глубина вперёд от лица в пикселях модели
	 */
	private static void quad(VertexConsumer vc, MatrixStack.Entry en, int light, int ov,
							 float fx, float fy, float w, float h,
							 float u0, float v0, float u1, float v1, boolean flipU, float z) {
		// Координаты модели головы: куб x∈[-4,4], y∈[-8,0], передняя грань z=-4. Единица = 1/16 блока.
		float xa = MIRROR_X ? 4f - fx : -4f + fx;
		float xb = MIRROR_X ? 4f - fx - w : -4f + fx + w;
		float ya = -8f + fy, yb = -8f + fy + h;
		float zz = (-4f - z) / 16f;
		xa /= 16f; xb /= 16f; ya /= 16f; yb /= 16f;

		float ua = flipU ? u1 : u0, ub = flipU ? u0 : u1;
		ua /= ATLAS_W; ub /= ATLAS_W; v0 /= ATLAS_H; v1 /= ATLAS_H;

		var m = en.getPositionMatrix();
		put(vc, en, m, xa, ya, zz, ua, v0, light, ov);
		put(vc, en, m, xb, ya, zz, ub, v0, light, ov);
		put(vc, en, m, xb, yb, zz, ub, v1, light, ov);
		put(vc, en, m, xa, yb, zz, ua, v1, light, ov);
	}

	private static void put(VertexConsumer vc, MatrixStack.Entry en, org.joml.Matrix4f m,
							float x, float y, float z, float u, float v, int light, int ov) {
		vc.vertex(m, x, y, z).color(1f, 1f, 1f, 1f).texture(u, v)
				.overlay(ov).light(light).normal(en, 0f, 0f, -1f);
	}
}
