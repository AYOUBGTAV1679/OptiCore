package dev.opticore.client.shader;

/**
 * GLSL for the entity and block-entity shadow casters: positions only, centre-relative, transformed by the shadow
 * camera's view-projection. The fragment stage writes nothing (the pass masks colour; depth is written
 * automatically). Kept free of Minecraft and GL dependencies so it can be validated and run by standalone tools.
 */
public final class ShadowEntityShaders {
    private ShadowEntityShaders() {}

    public static final String VERTEX = """
            #version 150
            in vec3 Position;
            uniform mat4 uShadowViewProjection;
            void main() {
                gl_Position = uShadowViewProjection * vec4(Position, 1.0);
            }
            """;

    public static final String FRAGMENT = """
            #version 150
            void main() {
            }
            """;
}
