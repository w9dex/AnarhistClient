package asura.client.render.world;

import asura.client.mixin.RenderTypeInvoker;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

public final class BlockOverlayShaders {
	private static final RenderType[] TYPES = {
		type("cloud", "core/block_overlay"),
		type("balatro", "core/block_overlay_balatro"),
		type("plasma", "core/block_overlay_plasma")};

	private BlockOverlayShaders() {
	}

	/** Call once on startup so the pipelines are registered before shaders are loaded. */
	public static void init() {
	}

	public static RenderType get(int index) {
		return TYPES[index];
	}

	private static RenderType type(String name, String fragment) {
		RenderPipeline pipeline = RenderPipelines.register(RenderPipeline.builder()
			.withLocation(id("pipeline/block_overlay_" + name))
			.withVertexShader(id("core/block_overlay"))
			.withFragmentShader(id(fragment))
			.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
			.withBindGroupLayout(BindGroupLayouts.PROJECTION)
			.withVertexBinding(0, DefaultVertexFormat.ENTITY)
			.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			// vanilla depth test, but without writing depth
			.withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(), false))
			.withCull(false)
			.build());
		return RenderTypeInvoker.asura$create("asura_block_overlay_" + name,
			RenderSetup.builder(pipeline).createRenderSetup());
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("asura", path);
	}
}
