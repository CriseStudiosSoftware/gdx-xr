package com.crisestudios.gdx.xr.examples.orbs;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;

/** One floating orb: bobs around its anchor, pops with a short grow-and-fade animation. */
final class Orb {

	enum State {
		INACTIVE, ACTIVE, POPPING
	}

	static final float POP_SECONDS = 0.25f;

	final ModelInstance instance;
	final Vector3 anchor = new Vector3();
	/** Current center (anchor + bobbing), updated by {@link #update}. */
	final Vector3 center = new Vector3();
	private final ColorAttribute color;
	private final BlendingAttribute blending;

	State state = State.INACTIVE;
	float radius;
	int points;
	/** Seconds until an inactive orb respawns, or time since popping. */
	float timer;
	private float phase, bobSpeed, bobHeight;

	/** @param model a sphere of radius 1 */
	Orb (Model model) {
		instance = new ModelInstance(model);
		Material material = instance.materials.get(0);
		color = (ColorAttribute)material.get(ColorAttribute.Diffuse);
		blending = new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, 1f);
		material.set(blending);
	}

	/** Places the orb and makes it poppable. */
	void spawn (float x, float y, float z, float radius, int points, Color tint) {
		anchor.set(x, y, z);
		this.radius = radius;
		this.points = points;
		color.color.set(tint);
		blending.opacity = 1f;
		phase = MathUtils.random(MathUtils.PI2);
		bobSpeed = points > 1 ? 2.5f : 1.2f;
		bobHeight = points > 1 ? 0.12f : 0.05f;
		state = State.ACTIVE;
		timer = 0f;
		update(0f);
	}

	/** Starts the pop animation. */
	void pop () {
		state = State.POPPING;
		timer = 0f;
	}

	/** Hides the orb; it respawns after {@code delay} seconds (negative = never). */
	void deactivate (float delay) {
		state = State.INACTIVE;
		timer = delay;
	}

	/** Advances bobbing / pop animation and updates the transform. */
	void update (float delta) {
		phase += delta * bobSpeed;
		center.set(anchor).add(0f, MathUtils.sin(phase) * bobHeight, 0f);
		float scale = radius;
		if (state == State.POPPING) {
			timer += delta;
			float t = Math.min(timer / POP_SECONDS, 1f);
			scale = radius * (1f + 1.5f * t);
			blending.opacity = 1f - t;
		}
		instance.transform.setToTranslation(center).scale(scale, scale, scale);
	}

	boolean isActive () {
		return state == State.ACTIVE;
	}

	boolean isVisible () {
		return state != State.INACTIVE;
	}
}
