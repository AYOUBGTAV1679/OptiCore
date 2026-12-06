package dev.opticore.client.shader;

/**
 * GLSL sources of OptiCore's built-in fullscreen composite. Kept free of Minecraft and GL
 * dependencies so the interface contract and the shader text can be checked by standalone tests.
 *
 * <p>The fragment stage applies world colour grading, atmospheric fog and, when the optional shadow
 * uniforms are supplied, sun shadows. For every pixel it rebuilds the camera-relative world
 * position from the scene depth, moves it into the shadow camera's clip space and compares its
 * depth with the shadow map using 3x3 percentage-closer filtering. The shadow camera is centred on
 * the player camera, so camera-relative positions need no extra translation.</p>
 */
public final class FullscreenCompositeSources {
    private FullscreenCompositeSources() {}

    public static final String VERTEX = """
            #version 150
            out vec2 vUv;
            void main() {
                vec2 p;
                if (gl_VertexID == 0) p = vec2(-1.0, -1.0);
                else if (gl_VertexID == 1) p = vec2(3.0, -1.0);
                else p = vec2(-1.0, 3.0);
                gl_Position = vec4(p, 0.0, 1.0);
                vUv = p * 0.5 + 0.5;
            }
            """;

    public static final String FRAGMENT = """
            #version 150
            uniform sampler2D uSceneColor;
            uniform sampler2D uSceneDepth;
            uniform float uWarmth;
            uniform float uFogStrength;
            uniform vec3 uFogColor;
            uniform float uFogStart;
            uniform float uFogEnd;
            uniform float uExposure;
            uniform float uContrast;
            uniform float uSaturation;
            uniform mat4 uInverseProjection;
            uniform sampler2D uShadowMap;
            uniform mat4 uShadowViewProjection;
            uniform mat4 uViewInverse;
            uniform vec3 uSunDirection;
            // x: shadow texel size in UV, y: world units per shadow texel,
            // z: shadow depth range in blocks, w: shadow strength (0 disables shadows)
            uniform vec4 uShadowParams;
            uniform sampler2D uPreWaterDepth;
            uniform mat4 uViewProjection;
            // x: reflection strength (0 disables), y: ray length in blocks,
            // z: ray steps (at most 64), w: hit thickness in blocks
            uniform vec4 uReflectParams;
            in vec2 vUv;
            out vec4 fragColor;

            float shadowVisibility(vec3 relWorld, vec3 normal) {
                float texelWorld = uShadowParams.y;
                float facing = clamp(dot(normal, uSunDirection), 0.0, 1.0);
                // Normal offset removes most self-shadowing without lifting shadows off the ground.
                vec3 receiver = relWorld + normal * texelWorld * 1.5 * (1.0 - 0.5 * facing);
                vec4 shadowClip = uShadowViewProjection * vec4(receiver, 1.0);
                vec3 shadowCoord = shadowClip.xyz / shadowClip.w * 0.5 + 0.5;
                if (shadowCoord.x <= 0.0 || shadowCoord.x >= 1.0
                        || shadowCoord.y <= 0.0 || shadowCoord.y >= 1.0
                        || shadowCoord.z >= 1.0) {
                    return 1.0;
                }
                float depthBias = texelWorld * 1.5 / max(uShadowParams.z, 1.0);
                float lit = 0.0;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        float occluder = texture(uShadowMap, shadowCoord.xy + vec2(dx, dy) * uShadowParams.x).r;
                        lit += (shadowCoord.z - depthBias <= occluder) ? 1.0 : 0.0;
                    }
                }
                lit /= 9.0;
                vec2 edge = min(shadowCoord.xy, 1.0 - shadowCoord.xy);
                return mix(1.0, lit, smoothstep(0.0, 0.05, min(edge.x, edge.y)));
            }

            float distanceFromDepth(vec2 uv, float d) {
                vec4 v = uInverseProjection * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
                return abs(v.z / max(abs(v.w), 1.0e-6));
            }

            // Marches a reflected ray through the depth buffer. Returns the scene colour it lands on in
            // rgb and a 0..1 confidence in a (0 = nothing found, fall back to the sky colour).
            vec4 traceReflection(vec3 origin, vec3 direction) {
                float maxLength = uReflectParams.y;
                int steps = int(min(uReflectParams.z, 64.0));
                float stepLength = maxLength / max(float(steps), 1.0);
                float previousT = 0.0;
                float t = stepLength * 0.5;
                for (int i = 0; i < 64; i++) {
                    if (i >= steps) break;
                    vec4 clip = uViewProjection * vec4(origin + direction * t, 1.0);
                    if (clip.w <= 0.0) break;
                    vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
                    if (uv.x <= 0.0 || uv.x >= 1.0 || uv.y <= 0.0 || uv.y >= 1.0) break;
                    float sceneDepth = texture(uSceneDepth, uv).r;
                    if (sceneDepth < 1.0) {
                        float behind = clip.w - distanceFromDepth(uv, sceneDepth);
                        if (behind > 0.0 && behind < uReflectParams.w + clip.w * 0.02) {
                            // Refine between the last miss and this hit so edges stay sharp.
                            float lo = previousT;
                            float hi = t;
                            vec2 hitUv = uv;
                            for (int j = 0; j < 5; j++) {
                                float mid = 0.5 * (lo + hi);
                                vec4 c = uViewProjection * vec4(origin + direction * mid, 1.0);
                                vec2 muv = c.xy / c.w * 0.5 + 0.5;
                                float md = texture(uSceneDepth, muv).r;
                                bool inside = c.w > 0.0 && md < 1.0 && c.w - distanceFromDepth(muv, md) > 0.0;
                                if (inside) { hi = mid; hitUv = muv; } else { lo = mid; }
                            }
                            vec2 edge = min(hitUv, 1.0 - hitUv);
                            return vec4(texture(uSceneColor, hitUv).rgb, smoothstep(0.0, 0.08, min(edge.x, edge.y)));
                        }
                    }
                    previousT = t;
                    t += stepLength;
                }
                return vec4(0.0);
            }

            void main() {
                vec4 scene = texture(uSceneColor, vUv);
                vec3 exposed = scene.rgb * uExposure;
                vec3 contrasted = (exposed - vec3(0.5)) * uContrast + vec3(0.5);
                float luminance = dot(contrasted, vec3(0.2126, 0.7152, 0.0722));
                vec3 saturated = mix(vec3(luminance), contrasted, uSaturation);
                vec3 warmed = saturated * vec3(1.0 + uWarmth, 1.0, 1.0 - uWarmth);
                float depth = texture(uSceneDepth, vUv).r;
                // Reconstruct view-space position so fog distance is linear.
                vec4 clipPosition = vec4(vUv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                vec4 viewPosition = uInverseProjection * clipPosition;
                float viewDistance = abs(viewPosition.z / max(abs(viewPosition.w), 1.0e-6));
                float farHaze = smoothstep(uFogStart, uFogEnd, viewDistance) * uFogStrength;
                // Warmth and atmospheric fog are independent controls:
                // changing fog strength must never silently disable color grading.
                vec3 graded = warmed;

                // Derivatives must be taken in uniform control flow, so compute them unconditionally.
                vec3 relWorld = (uViewInverse * vec4(viewPosition.xyz / viewPosition.w, 1.0)).xyz;
                vec3 surface = cross(dFdx(relWorld), dFdy(relWorld));
                float surfaceLength = length(surface);
                if (uShadowParams.w > 0.0 && depth < 1.0 && surfaceLength > 1.0e-8) {
                    vec3 normal = surface / surfaceLength;
                    if (dot(normal, relWorld) > 0.0) normal = -normal;
                    float visibility = shadowVisibility(relWorld, normal);
                    // Faces turned away from the sun are already dark in vanilla lighting.
                    float sunFacing = smoothstep(0.0, 0.15, dot(normal, uSunDirection));
                    graded *= 1.0 - uShadowParams.w * (1.0 - visibility) * sunFacing;
                }

                // Reflections: horizontal translucent surfaces (water, ice, glass floors) are the pixels where
                // the scene depth is in front of the depth captured before translucent geometry was drawn.
                if (uReflectParams.x > 0.0 && depth < 1.0 && surfaceLength > 1.0e-8) {
                    vec3 surfaceNormal = surface / surfaceLength;
                    if (dot(surfaceNormal, relWorld) > 0.0) surfaceNormal = -surfaceNormal;
                    float preDistance = distanceFromDepth(vUv, texture(uPreWaterDepth, vUv).r);
                    bool translucentFront = preDistance - viewDistance > max(0.03, viewDistance * 0.002);
                    if (translucentFront && surfaceNormal.y > 0.92) {
                        vec3 viewDirection = normalize(relWorld);
                        vec3 reflected = vec3(viewDirection.x, -viewDirection.y, viewDirection.z);
                        float cosTheta = clamp(-viewDirection.y, 0.0, 1.0);
                        float fresnel = 0.04 + 0.96 * pow(1.0 - cosTheta, 5.0);
                        // Distant water gets the sky colour only: it skips the ray march entirely.
                        vec4 traced = viewDistance < 128.0 ? traceReflection(relWorld, reflected) : vec4(0.0);
                        vec3 reflectionColor = mix(uFogColor, traced.rgb, traced.a);
                        graded = mix(graded, reflectionColor, clamp(uReflectParams.x * fresnel * 2.0, 0.0, 1.0));
                    }
                }
                fragColor = vec4(mix(graded, uFogColor, farHaze), scene.a);
            }
            """;
}
