package asura.client.render.sdf;

import net.minecraft.client.renderer.BindGroupLayouts;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import asura.client.render.GuiBlur;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class SdfPipelines {
	public static final VertexFormat FORMAT = VertexFormat.builder(0)
		.addAttribute("Position", GpuFormat.RGB32_FLOAT)
		.addAttribute("UV0", GpuFormat.RG32_FLOAT)
		.addAttribute("Color", GpuFormat.RGBA8_UNORM)
		.addAttribute("UV1", GpuFormat.RG16_SINT)
		.addAttribute("UV2", GpuFormat.RG16_SINT)
		.build();

	public static final VertexFormat TEXT_FORMAT = VertexFormat.builder(0)
		.addAttribute("Position", GpuFormat.RGB32_FLOAT)
		.addAttribute("UV0", GpuFormat.RG32_FLOAT)
		.addAttribute("Color", GpuFormat.RGBA8_UNORM)
		.build();

	public static final RenderPipeline TEXT = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
		.withLocation(id("pipeline/msdf_text"))
		.withVertexShader(id("core/msdf_text"))
		.withFragmentShader(id("core/msdf_text"))
		.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
		.withVertexBinding(0, TEXT_FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withCull(false)
		.build());

	public static final RenderPipeline SHADOW = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
		.withLocation(id("pipeline/sdf_shadow"))
		.withVertexShader(id("core/sdf_shadow"))
		.withFragmentShader(id("core/sdf_shadow"))
		.withVertexBinding(0, FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withCull(false)
		.build());

	public static final RenderPipeline GLASS = RenderPipelines.register(glassBuilder().build());

	public static final RenderPipeline RECT = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
		.withLocation(id("pipeline/sdf_rect"))
		.withVertexShader(id("core/sdf_rect"))
		.withFragmentShader(id("core/sdf_rect"))
		.withVertexBinding(0, FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withCull(false)
		.build());

	public static final RenderPipeline OUTLINE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
		.withLocation(id("pipeline/sdf_outline"))
		.withVertexShader(id("core/sdf_rect"))
		.withFragmentShader(id("core/sdf_outline"))
		.withVertexBinding(0, FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withCull(false)
		.build());

	public static final RenderPipeline WHEEL = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
		.withLocation(id("pipeline/sdf_wheel"))
		.withVertexShader(id("core/sdf_rect"))
		.withFragmentShader(id("core/sdf_wheel"))
		.withVertexBinding(0, FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withCull(false)
		.build());

	public static final RenderPipeline GRADIENT = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
		.withLocation(id("pipeline/sdf_gradient"))
		.withVertexShader(id("core/sdf_rect"))
		.withFragmentShader(id("core/sdf_gradient"))
		.withVertexBinding(0, FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withCull(false)
		.build());

	public static final RenderPipeline HEAD = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
		.withLocation(id("pipeline/sdf_head"))
		.withVertexShader(id("core/sdf_rect"))
		.withFragmentShader(id("core/sdf_head"))
		.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
		.withVertexBinding(0, FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withCull(false)
		.build());

	private static RenderPipeline.Builder glassBuilder() {
		RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
			.withLocation(id("pipeline/sdf_glass"))
			.withVertexShader(id("core/sdf_glass"))
			.withFragmentShader(id("core/sdf_glass"))
			.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
			.withVertexBinding(0, FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withCull(false);
		if (GuiBlur.flipY()) {
			builder.withShaderDefine("FLIP_Y");
		}
		return builder;
	}

	private SdfPipelines() {
	}

	public static void init() {
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("asura", path);
	}
}
