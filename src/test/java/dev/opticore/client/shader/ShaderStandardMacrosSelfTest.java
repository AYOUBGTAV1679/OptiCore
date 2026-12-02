package dev.opticore.client.shader;

import dev.opticore.client.shader.ShaderStandardMacros.Environment;
import dev.opticore.client.shader.ShaderStandardMacros.Os;

import java.util.List;
import java.util.Set;

public final class ShaderStandardMacrosSelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    static Environment env(Os os, String vendor, String renderer, Set<String> ext) {
        return new Environment(12001, 320, 150, os, vendor, renderer, ext);
    }
    static final Environment ENV = env(Os.LINUX, "NVIDIA Corporation", "NVIDIA GeForce GTX 1060/PCIe/SSE2", Set.of());
    static int count(String text, String needle) { int c = 0, i = 0; while ((i = text.indexOf(needle, i)) >= 0) { c++; i += needle.length(); } return c; }

    public static void main(String[] a) {
        // version parsing (format from OptiFine docs: 1.9.4 -> 10904)
        check("1.20.1 -> 12001", ShaderStandardMacros.parseMinecraftVersion("1.20.1", 0) == 12001);
        check("1.9.4 -> 10904 (the documented example)", ShaderStandardMacros.parseMinecraftVersion("1.9.4", 0) == 10904);
        check("1.11.2 -> 11102 (the documented example)", ShaderStandardMacros.parseMinecraftVersion("1.11.2", 0) == 11102);
        check("1.20 -> 12000", ShaderStandardMacros.parseMinecraftVersion("1.20", 0) == 12000);
        check("snapshots and junk fall back", ShaderStandardMacros.parseMinecraftVersion("23w31a", 12001) == 12001
                && ShaderStandardMacros.parseMinecraftVersion(null, 7) == 7 && ShaderStandardMacros.parseMinecraftVersion("1.2.300", 5) == 5);
        check("GLSL strings", ShaderStandardMacros.parseGlsl("4.60 NVIDIA", 0) == 460 && ShaderStandardMacros.parseGlsl("1.50", 0) == 150
                && ShaderStandardMacros.parseGlsl("4.6", 0) == 460 && ShaderStandardMacros.parseGlsl("3.30 - Build 26.20", 0) == 330
                && ShaderStandardMacros.parseGlsl("OpenGL ES GLSL ES 3.20", 0) == 320 && ShaderStandardMacros.parseGlsl("garbage", 99) == 99);
        check("GL version 3.2 -> 320, 4.5 -> 450", ShaderStandardMacros.glVersion(3, 2) == 320 && ShaderStandardMacros.glVersion(4, 5) == 450);

        // classification
        check("vendors", "MC_GL_VENDOR_NVIDIA".equals(ShaderStandardMacros.vendorMacro("NVIDIA Corporation"))
                && "MC_GL_VENDOR_AMD".equals(ShaderStandardMacros.vendorMacro("Advanced Micro Devices, Inc."))
                && "MC_GL_VENDOR_ATI".equals(ShaderStandardMacros.vendorMacro("ATI Technologies Inc."))
                && "MC_GL_VENDOR_INTEL".equals(ShaderStandardMacros.vendorMacro("Intel"))
                && "MC_GL_VENDOR_MESA".equals(ShaderStandardMacros.vendorMacro("Mesa/X.org"))
                && "MC_GL_VENDOR_XORG".equals(ShaderStandardMacros.vendorMacro("X.Org"))
                && "MC_GL_VENDOR_OTHER".equals(ShaderStandardMacros.vendorMacro("ARM")) && "MC_GL_VENDOR_OTHER".equals(ShaderStandardMacros.vendorMacro("")));
        check("renderers", "MC_GL_RENDERER_GEFORCE".equals(ShaderStandardMacros.rendererMacro("NVIDIA GeForce RTX 3060"))
                && "MC_GL_RENDERER_QUADRO".equals(ShaderStandardMacros.rendererMacro("Quadro P2000"))
                && "MC_GL_RENDERER_RADEON".equals(ShaderStandardMacros.rendererMacro("AMD Radeon RX 580 Series (radeonsi)"))
                && "MC_GL_RENDERER_INTEL".equals(ShaderStandardMacros.rendererMacro("Intel(R) UHD Graphics 620"))
                && "MC_GL_RENDERER_GALLIUM".equals(ShaderStandardMacros.rendererMacro("Gallium 0.4 on llvmpipe"))
                && "MC_GL_RENDERER_MESA".equals(ShaderStandardMacros.rendererMacro("Mesa DRI"))
                && "MC_GL_RENDERER_OTHER".equals(ShaderStandardMacros.rendererMacro("Mali-G78")));

        String simple = "#version 150\nuniform sampler2D tex;\nvoid main() {}\n";
        var r = ShaderStandardMacros.inject(simple, ENV);
        String[] lines = r.source().split("\n");
        check("macros come right after #version", lines[0].equals("#version 150") && lines[1].equals("#define MC_VERSION 12001"));
        check("GL/GLSL values", r.source().contains("#define MC_GL_VERSION 320\n") && r.source().contains("#define MC_GLSL_VERSION 150\n"));
        check("exactly one OS, one vendor, one renderer macro", count(r.source(), "#define MC_OS_") == 1 && count(r.source(), "#define MC_GL_VENDOR_") == 1
                && count(r.source(), "#define MC_GL_RENDERER_") == 1 && r.source().contains("#define MC_OS_LINUX\n"));
        check("the original source follows unchanged", r.source().endsWith("uniform sampler2D tex;\nvoid main() {}\n"));
        check("inserted line count matches reality", r.insertedLines() == r.source().split("\n", -1).length - simple.split("\n", -1).length);
        check("neutral option macros", r.source().contains("#define MC_RENDER_QUALITY 1.0\n") && r.source().contains("#define MC_HAND_DEPTH 0.125\n"));
        check("unsupported features are NOT claimed", !r.source().contains("MC_NORMAL_MAP") && !r.source().contains("MC_SPECULAR_MAP")
                && !r.source().contains("MC_FXAA") && !r.source().contains("MC_RENDER_STAGE") && !r.source().contains("MC_TEXTURE_FORMAT"));

        // placement edge cases
        var withComments = ShaderStandardMacros.inject("// pack header\n/* block\ncomment */\n  #  version 330 core\nvoid main(){}\n", ENV);
        check("leading comments and a spaced #version are handled", withComments.source().indexOf("#define MC_VERSION") > withComments.source().indexOf("version 330 core")
                && withComments.source().startsWith("// pack header"));
        var crlf = ShaderStandardMacros.inject("#version 150\r\nvoid main(){}\r\n", ENV);
        check("CRLF input: macros after the version line, body intact", crlf.source().startsWith("#version 150\r\n#define MC_VERSION") && crlf.source().endsWith("void main(){}\r\n"));
        var noNewline = ShaderStandardMacros.inject("#version 150", ENV);
        check("version line without a newline is terminated first", noNewline.source().startsWith("#version 150\n#define MC_VERSION"));
        var none = ShaderStandardMacros.inject("void main(){}\n", ENV);
        check("no #version: macros go to the top", none.source().startsWith("#define MC_VERSION 12001\n") && none.source().endsWith("void main(){}\n"));
        var trap = ShaderStandardMacros.inject("/* #version 120 inside a comment */\nvoid main(){}\n", ENV);
        check("a #version inside a comment is not mistaken for the directive", trap.source().startsWith("#define MC_VERSION"));
        var open = ShaderStandardMacros.inject("/* never closed\n#version 150\n", ENV);
        check("unterminated comment: macros added at the top, nothing crashes", open.source().startsWith("#define MC_VERSION"));
        check("empty source works", ShaderStandardMacros.inject("", ENV).source().startsWith("#define MC_VERSION 12001\n"));

        // no redefinition
        String own = "#version 150\n#define MC_VERSION 11605\n#  define   MC_OS_LINUX\nvoid main(){}\n";
        var dedupe = ShaderStandardMacros.inject(own, ENV);
        check("macros the pack already defines are not defined twice", count(dedupe.source(), "#define MC_VERSION") == 1 && count(dedupe.source(), "MC_OS_LINUX") == 1
                && dedupe.source().contains("#define MC_VERSION 11605"));
        check("a macro that only shares a prefix is not mistaken for a definition", count(ShaderStandardMacros.inject("#version 150\n#define MC_VERSION_FIX 1\n", ENV).source(), "#define MC_VERSION 12001") == 1);

        // extensions
        String ext = "#version 150\n#ifdef MC_GL_ARB_shader_texture_lod\n#endif\n#ifdef MC_GL_EXT_other\n#endif\n";
        var supported = ShaderStandardMacros.inject(ext, env(Os.LINUX, "x", "y", Set.of("GL_ARB_shader_texture_lod")));
        check("only referenced AND supported extension macros are defined", supported.source().contains("#define MC_GL_ARB_shader_texture_lod\n")
                && !supported.source().contains("#define MC_GL_EXT_other"));
        check("no supported extensions means none are defined", !ShaderStandardMacros.inject(ext, ENV).source().contains("#define MC_GL_ARB_shader_texture_lod"));
        check("vendor/renderer/version names are never treated as extensions", !ShaderStandardMacros.inject("#version 150\n#if defined(MC_GL_VENDOR_NVIDIA) && MC_GL_VERSION > 100\n#endif\n",
                env(Os.LINUX, "NVIDIA", "x", Set.of("GL_VENDOR_NVIDIA", "GL_VERSION"))).source().contains("#define MC_GL_VENDOR_NVIDIA\n#define MC_GL_VENDOR"));
        for (Os os : Os.values()) check("OS macro for " + os, ShaderStandardMacros.inject("#version 150\n", env(os, "x", "y", Set.of())).source().contains("#define MC_OS_" + os.name() + "\n"));

        // idempotence
        var twice = ShaderStandardMacros.inject(r.source(), ENV);
        check("injecting twice changes nothing", twice.source().equals(r.source()) && twice.insertedLines() == 0);

        System.out.println("ShaderStandardMacrosSelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
