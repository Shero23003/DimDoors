package org.dimdev.dimdoors.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.ShaderInstance;

@Environment(EnvType.CLIENT)
public class ModShaders {
	private static ShaderInstance DIMENSIONAL_PORTAL = null;
	private static ShaderInstance WORLD_THREAD_GLINT;
	private static ShaderInstance REALITY_WEAVE_GLINT;

	public static void setDimensionalPortal(ShaderInstance dimensionalPortal) {
		DIMENSIONAL_PORTAL = dimensionalPortal;
	}

	public static void setWorldThreadGlint(ShaderInstance shader) {
		WORLD_THREAD_GLINT = shader;
	}

	public static ShaderInstance getWorldThreadGlint() {
		return WORLD_THREAD_GLINT;
	}

	public static void setRealityWeaveGlint(ShaderInstance shader) {
		REALITY_WEAVE_GLINT = shader;
	}

	public static ShaderInstance getRealityWeaveGlint() {
		return REALITY_WEAVE_GLINT;
	}

	public static ShaderInstance getDimensionalPortal() {
		return DIMENSIONAL_PORTAL;
	}
}
