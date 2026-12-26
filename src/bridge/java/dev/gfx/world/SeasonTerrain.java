package dev.gfx.world;

public final class SeasonTerrain {
    private static volatile boolean vertexReady;
    private static volatile boolean fragmentReady;

    private SeasonTerrain() {}

    public static boolean ready() {
        return vertexReady && fragmentReady;
    }

    public static String vertexSource(String source) {
        String position = "gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);";
        vertexReady = source.contains("void main()") && source.contains(position);
        if (!vertexReady) return source;
        return source.replace("void main()", """
            #ifdef RUHTLES_SEASON_TERRAIN
            layout(location = 5) out vec3 ruhtlesSeasonPosition;
            #endif
            void main()""").replace(position, position + """

            #ifdef RUHTLES_SEASON_TERRAIN
                ruhtlesSeasonPosition = pos;
            #endif
            """);
    }

    public static String fragmentSource(String source) {
        String fog = "fragColor = calculateFinalColor(color);";
        fragmentReady = source.contains("void main()") && source.contains(fog);
        if (!fragmentReady) return source;
        return source.replace("void main()", """
            #ifdef RUHTLES_SEASON_TERRAIN
            #define RUHTLES_WORLD_CORE
            #include <ruhtles:world.glsl>
            #include <ruhtles:season_sky.glsl>
            #include <ruhtles:season_terrain.glsl>
            layout(location = 5) in vec3 ruhtlesSeasonPosition;
            #endif
            void main()""").replace(fog, """
                #ifdef RUHTLES_SEASON_TERRAIN
                worldSetup();
                seasonSetup();
                if (wf(115) > 0.5 && W_underwater < 0.5) {
                    color.rgb = landMaterial(color.rgb, ruhtlesSeasonPosition, sphericalVertexDistance);
                }
                #endif
                """ + fog);
    }
}
