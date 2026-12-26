package dev.gfx.canvas;

import dev.lib.Color;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.boot.Ruhtles;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class Pipelines {
    public static final VertexFormat CORNER_FORMAT = VertexFormat.builder(0)
        .addAttribute("Corner", GpuFormat.RG32_FLOAT)
        .build();

    public static final VertexFormat INSTANCE_FORMAT = VertexFormat.builder(1)
        .addAttribute("Frame0", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Frame1", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Radius", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Params", GpuFormat.RGBA32_FLOAT)
        .addAttribute("UV", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Clip", GpuFormat.RGBA32_FLOAT)
        .addAttribute("ClipRadius", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Extra", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Colors", GpuFormat.RGBA32_UINT)
        .build();

    public static final VertexFormat BLUR_FORMAT = VertexFormat.builder(0)
        .addAttribute("Position", GpuFormat.RG32_FLOAT)
        .addAttribute("Params", GpuFormat.RGBA32_FLOAT)
        .build();

    public static final RenderPipeline SHAPE = RenderPipelines.register(RenderPipeline.builder()
        .withLocation(id("pipeline/shape"))
        .withVertexShader(id("core/shape"))
        .withFragmentShader(id("core/shape"))
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withCull(false)
        .withVertexBinding(0, CORNER_FORMAT)
        .withVertexBinding(1, INSTANCE_FORMAT)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build());

    public static final RenderPipeline GLOW = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
        .withLocation(id("pipeline/glow"))
        .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .withCull(false)
        .build());

    public static final RenderPipeline GLOW_XRAY = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
        .withLocation(id("pipeline/glow_xray"))
        .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
        .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
        .withCull(false)
        .build());

    public static final RenderPipeline SURFACE = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
        .withLocation(id("pipeline/surface"))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
        .withCull(false)
        .build());

    public static final RenderPipeline WORLD_TRANSLUCENT = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
        .withLocation(id("pipeline/world_translucent"))
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .withCull(false)
        .build());

    public static final RenderPipeline[][] CHAMS = {
        { chams("spirit", "SPIRIT", false), chams("spirit_hidden", "SPIRIT", true) },
        { chams("flat", "FLAT", false), chams("flat_hidden", "FLAT", true) },
        { chams("textured", "TEXTURED", false), chams("textured_hidden", "TEXTURED", true) },
        { chams("glass", "GLASS", false), chams("glass_hidden", "GLASS", true) },
    };

    public static final RenderPipeline HAND_GLOW = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(id("pipeline/hand_glow"))
        .withVertexShader(id("core/hand_glow"))
        .withFragmentShader(id("core/hand_glow"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withVertexBinding(0, DefaultVertexFormat.ENTITY)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .build());

    public static final RenderPipeline[] HAND_STYLES = {
        handStyle("nebula", "NEBULA", BlendFunction.TRANSLUCENT),
        handStyle("plasma", "PLASMA", BlendFunction.ADDITIVE),
        handStyle("hologram", "HOLOGRAM", BlendFunction.TRANSLUCENT),
    };

    public static final RenderPipeline HAND_FX = RenderPipelines.register(RenderPipeline.builder()
        .withLocation(id("pipeline/hand_fx"))
        .withVertexShader(id("core/hand_outline"))
        .withFragmentShader(id("core/hand_fx"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build());

    public static final RenderPipeline HAND_FX_COPY = RenderPipelines.register(RenderPipeline.builder()
        .withLocation(id("pipeline/hand_fx_copy"))
        .withVertexShader(id("core/hand_outline"))
        .withFragmentShader(id("core/hand_fx_copy"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build());

    public static final RenderPipeline HAND_OUTLINE = RenderPipelines.register(RenderPipeline.builder()
        .withLocation(id("pipeline/hand_outline"))
        .withVertexShader(id("core/hand_outline"))
        .withFragmentShader(id("core/hand_outline"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build());

    private static final VertexFormat SKY_FORMAT = VertexFormat.builder(0)
        .addAttribute("Corner", GpuFormat.RG32_FLOAT)
        .addAttribute("RayAndPhase", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Tint", GpuFormat.RGBA32_FLOAT)
        .build();
    private static final String[] SKY_SHADERS = { "crimea", "vortex", "nebula_warp", "nebula", "plasma", "atmosphere" };
    public static final RenderPipeline[] SKY = sky();

    public static final BindGroupLayout SEASON_WORLD = BindGroupLayout.builder()
        .withUniform("WorldSampler", UniformType.COMBINED_IMAGE_SAMPLER)
        .build();

    public static final BindGroupLayout SEASON_MATERIALS = BindGroupLayout.builder()
        .withUniform("MaterialsSampler", UniformType.COMBINED_IMAGE_SAMPLER)
        .build();
    public static final RenderPipeline SEASON_SOLID = seasonTerrain(RenderPipelines.SOLID_TERRAIN, false);
    public static final RenderPipeline SEASON_SOLID_MULTIDRAW = seasonTerrain(RenderPipelines.SOLID_TERRAIN_MULTIDRAW, false);
    public static final RenderPipeline SEASON_CUTOUT = seasonTerrain(RenderPipelines.CUTOUT_TERRAIN, true);
    public static final RenderPipeline SEASON_CUTOUT_MULTIDRAW = seasonTerrain(RenderPipelines.CUTOUT_TERRAIN_MULTIDRAW, true);
    private static final VertexFormat SEASON_SKY_FORMAT = VertexFormat.builder(0)
        .addAttribute("ClipPosition", GpuFormat.RGBA32_FLOAT)
        .addAttribute("Direction", GpuFormat.RGB32_FLOAT)
        .build();

    public static final RenderPipeline SEASON_SKY = RenderPipelines.register(RenderPipeline.builder()
        .withLocation(id("pipeline/season_sky"))
        .withVertexShader(id("core/season_sky"))
        .withFragmentShader(id("core/season_sky"))
        .withVertexBinding(0, SEASON_SKY_FORMAT)
        .withBindGroupLayout(SEASON_WORLD)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withCull(false)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .build());

    public static final RenderPipeline SEASON_SKY_COMPOSITE = RenderPipelines.register(RenderPipeline.builder()
        .withLocation(id("pipeline/season_sky_composite"))
        .withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
        .withFragmentShader(Identifier.withDefaultNamespace("core/blit_screen"))
        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withCull(false)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .build());

    public static final RenderPipeline SEASON_WATER_MASK = RenderPipelines.register(RenderPipeline.builder()
        .withLocation(id("pipeline/season_water_mask"))
        .withVertexShader(id("core/season_water_mask"))
        .withFragmentShader(id("core/season_water_mask"))
        .withVertexBinding(0, SEASON_SKY_FORMAT)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withDepthStencilState(DepthStencilState.DEFAULT)
        .withCull(false)
        .withColorTargetState(new ColorTargetState(java.util.Optional.empty(), GpuFormat.R16_FLOAT, ColorTargetState.WRITE_RED))
        .build());
    public static final RenderPipeline SEASON_WATER = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(id("pipeline/season_water"))
        .withVertexShader(id("core/season_water"))
        .withFragmentShader(id("core/season_water"))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
        .withBindGroupLayout(SEASON_WORLD)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
        .withCull(false)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .build());
    public static final RenderPipeline ESP_BOX = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(id("pipeline/esp_box"))
        .withVertexShader(id("core/esp_box"))
        .withFragmentShader(id("core/esp_box"))
        .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withCull(false)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
        .build());

    public static final RenderPipeline SNOW = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(id("pipeline/snow"))
        .withVertexShader(id("core/snow"))
        .withFragmentShader(id("core/snow"))
        .withVertexBinding(0, DefaultVertexFormat.ENTITY)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withCull(false)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .build());

    public static final RenderPipeline SNOW_COVER = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(id("pipeline/snow_cover"))
        .withVertexShader(id("core/snow_cover"))
        .withFragmentShader(id("core/snow_cover"))
        .withVertexBinding(0, DefaultVertexFormat.ENTITY)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withCull(false)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withDepthStencilState(DepthStencilState.DEFAULT)
        .build());

    public static final RenderPipeline ANGEL_GLOW = angel("glow", "GLOW", BlendFunction.LIGHTNING);
    public static final RenderPipeline ANGEL_SOLID = angel("solid", "SOLID", BlendFunction.TRANSLUCENT);

    public static final RenderPipeline BLUR_DOWN =RenderPipelines.register(blur("pipeline/blur_down", "core/blur_down"));
    public static final RenderPipeline BLUR_UP = RenderPipelines.register(blur("pipeline/blur_up", "core/blur_up"));

    /** The material map of a styled character (see core/character_material.fsh). */
    public static final BindGroupLayout MATERIAL_SAMPLER = BindGroupLayout.builder()
        .withUniform("MaterialSampler", UniformType.COMBINED_IMAGE_SAMPLER)
        .build();

    /**
     * Characters in the Ruthless style: an entity cutout with latex, leather, satin, metal and gem surfaces from a
     * material map, lit like any entity (light map, overlay, fog).
     */
    public static final RenderPipeline CHARACTER_MATERIAL = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(id("pipeline/character_material"))
        .withVertexShader(id("core/character_material"))
        .withFragmentShader(id("core/character_material"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
        .withBindGroupLayout(BindGroupLayouts.LIGHTING)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
        .withBindGroupLayout(MATERIAL_SAMPLER)
        .withVertexBinding(0, DefaultVertexFormat.ENTITY)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withDepthStencilState(DepthStencilState.DEFAULT)
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withCull(false)
        .build());

    private Pipelines() {
    }

    public static void init() {
    }

    private static RenderPipeline chams(String name, String define, boolean hidden) {
        return RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(id("pipeline/chams_" + name))
            .withVertexShader(id("core/chams"))
            .withFragmentShader(id("core/chams"))
            .withShaderDefine(define)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0, DefaultVertexFormat.ENTITY)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(new DepthStencilState(hidden ? CompareOp.LESS_THAN : CompareOp.GREATER_THAN_OR_EQUAL, false))
            .build());
    }

    private static RenderPipeline angel(String name, String define, BlendFunction blend) {
        return RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(id("pipeline/angel_" + name))
            .withVertexShader(id("core/angel"))
            .withFragmentShader(id("core/angel"))
            .withShaderDefine(define)
            .withVertexBinding(0, DefaultVertexFormat.ENTITY)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withCull(false)
            .withColorTargetState(new ColorTargetState(blend))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
            .build());
    }

    private static RenderPipeline handStyle(String name, String define, BlendFunction blend) {
        return RenderPipelines.register(RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(id("pipeline/hand_" + name))
            .withVertexShader(id("core/hand_glow"))
            .withFragmentShader(id("core/hand_style"))
            .withShaderDefine(define)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0, DefaultVertexFormat.ENTITY)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(blend))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
            .build());
    }

    private static RenderPipeline seasonTerrain(RenderPipeline vanilla, boolean cutout) {
        var pipeline = RenderPipeline.builder()
            .withLocation(id("pipeline/season_" + vanilla.getLocation().getPath()))
            .withVertexShader(vanilla.getShaders().get(com.mojang.renderpearl.api.pipeline.ShaderType.VERTEX))
            .withFragmentShader(vanilla.getShaders().get(com.mojang.renderpearl.api.pipeline.ShaderType.FRAGMENT))
            .withPrimitiveTopology(vanilla.getPrimitiveTopology())
            .withPolygonMode(vanilla.getPolygonMode())
            .withDepthStencilState(vanilla.getDepthStencilState())
            .withColorTargetState(vanilla.getColorTargetStates().getFirst())
            .withCull(vanilla.isCull())
            .withShaderDefine("RUHTLES_SEASON_TERRAIN");
        vanilla.getShaderDefines().flags().forEach(pipeline::withShaderDefine);
        if (cutout) {
            String value = vanilla.getShaderDefines().values().get("ALPHA_CUTOUT");
            pipeline.withShaderDefine("ALPHA_CUTOUT", Float.parseFloat(value));
        }
        for (int i = 0; i < vanilla.getVertexFormatBindings().size(); i++) {
            var format = vanilla.getVertexFormatBinding(i);
            if (format != null) pipeline.withVertexBinding(i, format);
        }
        vanilla.getBindGroupLayouts().forEach(pipeline::withBindGroupLayout);
        return RenderPipelines.register(pipeline.withBindGroupLayout(SEASON_WORLD).withBindGroupLayout(SEASON_MATERIALS).build());
    }
    private static RenderPipeline[] sky() {
        RenderPipeline[] pipelines = new RenderPipeline[SKY_SHADERS.length];
        for (int i = 0; i < SKY_SHADERS.length; i++) {
            pipelines[i] = RenderPipelines.register(RenderPipeline.builder()
                .withLocation(id("pipeline/sky_shader_" + SKY_SHADERS[i]))
                .withVertexShader(id("core/sky_position"))
                .withFragmentShader(id("core/sky_shader_" + SKY_SHADERS[i]))
                .withVertexBinding(0, SKY_FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withCull(false)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .build());
        }
        return pipelines;
    }

    private static RenderPipeline blur(String location, String fragmentShader) {
        return RenderPipeline.builder()
            .withLocation(id(location))
            .withVertexShader(id("core/blur"))
            .withFragmentShader(id(fragmentShader))
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withCull(false)
            .withVertexBinding(0, BLUR_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, path);
    }
}
