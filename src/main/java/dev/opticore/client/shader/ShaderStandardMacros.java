package dev.opticore.client.shader;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OptiFine's "standard macros": #defines inserted right after the #version line of every shader file
 * (MC_VERSION, MC_GL_VERSION, MC_GLSL_VERSION, MC_OS_*, MC_GL_VENDOR_*, MC_GL_RENDERER_*, referenced MC_GL_<extension>, and a few option macros).
 * Source of the list and value formats: OptiFine's public doc "shaders.txt" ("Standard Macros"). Pure text logic, no GL.
 *
 * Without them, a pack's "#if MC_VERSION >= 11300" silently evaluates as false (undefined macros are 0 in GLSL),
 * selecting the wrong code path with no error.
 *
 * Deliberately NOT defined (OptiCore does not provide the feature): MC_NORMAL_MAP, MC_SPECULAR_MAP, MC_FXAA_LEVEL, MC_OLD_*,
 * MC_ANISOTROPIC_FILTERING, MC_TEXTURE_FORMAT_*, and the MC_RENDER_STAGE_* constants. MC_RENDER_QUALITY, MC_SHADOW_QUALITY and
 * MC_HAND_DEPTH get OptiFine's neutral/default values because OptiCore has no matching settings.
 */
public final class ShaderStandardMacros {
    public enum Os { WINDOWS, MAC, LINUX, OTHER }

    public record Environment(int minecraftVersion, int glVersion, int glslVersion, Os os,
                              String glVendor, String glRenderer, Set<String> supportedExtensions) {
        public Environment {
            glVendor = glVendor == null ? "" : glVendor;
            glRenderer = glRenderer == null ? "" : glRenderer;
            supportedExtensions = Set.copyOf(supportedExtensions);
        }
    }

    /** @param insertedLines how many lines were added after #version (compiler line numbers shift by this much) */
    public record Result(String source, int insertedLines, List<String> defined) {
        public Result { defined = List.copyOf(defined); }
    }

    private static final Pattern VERSION_NUMBER = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    private static final Pattern EXTENSION_MACRO = Pattern.compile("\\bMC_(GL_[A-Za-z0-9_]+)\\b");

    private ShaderStandardMacros() {}

    /** "1.20.1" -> 12001, "1.9.4" -> 10904, "1.20" -> 12000. Returns fallback when the text is not a release version. */
    public static int parseMinecraftVersion(String name, int fallback) {
        if (name == null) return fallback;
        Matcher m = VERSION_NUMBER.matcher(name.trim());
        if (!m.matches()) return fallback;
        int major = Integer.parseInt(m.group(1)), minor = Integer.parseInt(m.group(2));
        int patch = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        if (major > 99 || minor > 99 || patch > 99) return fallback;
        return major * 10000 + minor * 100 + patch;
    }

    /** "4.60 NVIDIA" -> 460, "1.50" -> 150, "4.6" -> 460, "3.30 - Build 1" -> 330. Returns fallback if unreadable. */
    public static int parseGlsl(String versionString, int fallback) {
        if (versionString == null) return fallback;
        Matcher m = Pattern.compile("(\\d+)\\.(\\d+)").matcher(versionString);
        if (!m.find()) return fallback;
        String minor = m.group(2);
        minor = minor.length() == 1 ? minor + "0" : minor.substring(0, 2);
        return Integer.parseInt(m.group(1)) * 100 + Integer.parseInt(minor);
    }

    /** OpenGL 3.2 -> 320. */
    public static int glVersion(int major, int minor) {
        return major * 100 + minor * 10;
    }

    static String vendorMacro(String vendor) {
        String v = vendor.toLowerCase(Locale.ROOT);
        if (v.contains("nvidia")) return "MC_GL_VENDOR_NVIDIA";
        if (v.contains("advanced micro devices") || v.contains("amd")) return "MC_GL_VENDOR_AMD";
        if (v.contains("ati")) return "MC_GL_VENDOR_ATI";
        if (v.contains("intel")) return "MC_GL_VENDOR_INTEL";
        if (v.contains("mesa")) return "MC_GL_VENDOR_MESA";
        if (v.contains("x.org") || v.contains("xorg")) return "MC_GL_VENDOR_XORG";
        return "MC_GL_VENDOR_OTHER";
    }

    /** Most specific names first; OptiFine's own precedence was not verified. */
    static String rendererMacro(String renderer) {
        String r = renderer.toLowerCase(Locale.ROOT);
        if (r.contains("geforce")) return "MC_GL_RENDERER_GEFORCE";
        if (r.contains("quadro")) return "MC_GL_RENDERER_QUADRO";
        if (r.contains("radeon")) return "MC_GL_RENDERER_RADEON";
        if (r.contains("intel")) return "MC_GL_RENDERER_INTEL";
        if (r.contains("gallium")) return "MC_GL_RENDERER_GALLIUM";
        if (r.contains("mesa")) return "MC_GL_RENDERER_MESA";
        return "MC_GL_RENDERER_OTHER";
    }

    /** The macros that apply to this source, as "NAME" or "NAME value" strings (extension macros only when referenced and supported). */
    public static List<String> macrosFor(Environment env, String source) {
        List<String> macros = new ArrayList<>();
        macros.add("MC_VERSION " + env.minecraftVersion());
        macros.add("MC_GL_VERSION " + env.glVersion());
        macros.add("MC_GLSL_VERSION " + env.glslVersion());
        macros.add(switch (env.os()) {
            case WINDOWS -> "MC_OS_WINDOWS";
            case MAC -> "MC_OS_MAC";
            case LINUX -> "MC_OS_LINUX";
            case OTHER -> "MC_OS_OTHER";
        });
        macros.add(vendorMacro(env.glVendor()));
        macros.add(rendererMacro(env.glRenderer()));
        macros.add("MC_RENDER_QUALITY 1.0");
        macros.add("MC_SHADOW_QUALITY 1.0");
        macros.add("MC_HAND_DEPTH 0.125");
        Matcher m = EXTENSION_MACRO.matcher(source);
        Set<String> referenced = new LinkedHashSet<>();
        while (m.find()) {
            String token = m.group(1); // e.g. GL_ARB_shader_texture_lod
            if (token.equals("GL_VERSION") || token.startsWith("GL_VENDOR_") || token.startsWith("GL_RENDERER_")) continue;
            if (env.supportedExtensions().contains(token)) referenced.add("MC_" + token);
        }
        macros.addAll(referenced);
        return macros;
    }

    /** Inserts the standard macros after the #version line (or at the start if there is none), skipping names the pack already defines. */
    public static Result inject(String source, Environment env) {
        List<String> defined = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        for (String macro : macrosFor(env, source)) {
            String name = macro.contains(" ") ? macro.substring(0, macro.indexOf(' ')) : macro;
            if (alreadyDefined(source, name)) continue;
            block.append("#define ").append(macro).append('\n');
            defined.add(macro);
        }
        if (defined.isEmpty()) return new Result(source, 0, defined);

        int at = insertionPoint(source);
        StringBuilder out = new StringBuilder(source.length() + block.length() + 1);
        out.append(source, 0, at);
        if (at > 0 && source.charAt(at - 1) != '\n') out.append('\n');
        out.append(block).append(source, at, source.length());
        return new Result(out.toString(), defined.size(), defined);
    }

    private static boolean alreadyDefined(String source, String name) {
        return Pattern.compile("(?m)^[ \\t]*#[ \\t]*define[ \\t]+" + Pattern.quote(name) + "\\b").matcher(source).find();
    }

    /** Index just after the end of the #version line, or 0 when the source has no leading #version directive. */
    static int insertionPoint(String s) {
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
                continue;
            }
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                if (end < 0) return 0; // unterminated comment: leave the source alone
                i = end + 2;
                continue;
            }
            break;
        }
        if (i >= n || s.charAt(i) != '#') return 0;
        int j = i + 1;
        while (j < n && (s.charAt(j) == ' ' || s.charAt(j) == '\t')) j++;
        if (!s.startsWith("version", j)) return 0;
        int eol = s.indexOf('\n', j);
        return eol < 0 ? n : eol + 1;
    }
}
