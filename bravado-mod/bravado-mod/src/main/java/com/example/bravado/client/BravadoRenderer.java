package com.example.bravado.client;

import com.example.bravado.BravadoMod;
import com.example.bravado.client.face.FaceLayer;
import com.example.bravado.entity.BravadoEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

/** Рендерер NPC: стандартная модель игрока (скин 64x64) + слой анимированного лица. */
public class BravadoRenderer extends BipedEntityRenderer<BravadoEntity, PlayerEntityModel<BravadoEntity>> {

	private static final Identifier TEXTURE =
			Identifier.of(BravadoMod.MOD_ID, "textures/entity/bravado.png");

	public BravadoRenderer(EntityRendererFactory.Context ctx) {
		// false = «толстые» руки 4px (классический скин); true для Alex-скина с 3px руками
		super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
		addFeature(new HeldItemFeatureRenderer<>(this, ctx.getHeldItemRenderer()));
		addFeature(new FaceLayer(this)); // лицо рисуется после головы
	}

	@Override
	public Identifier getTexture(BravadoEntity entity) {
		return TEXTURE;
	}
}
