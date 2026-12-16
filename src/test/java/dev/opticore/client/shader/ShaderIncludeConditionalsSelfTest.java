package dev.opticore.client.shader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Include expansion with preprocessor conditionals, on temporary packs shaped like real ones. */
public final class ShaderIncludeConditionalsSelfTest {
    private static int checks;

    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory("opticore-cond");
        try {
            irisBranch(root.resolve("iris"));
            definesDriveIncludes(root.resolve("defines"));
            versionChecks(root.resolve("version"));
            undecided(root.resolve("undecided"));
            elifChain(root.resolve("elif"));
            activeMissingStillFails(root.resolve("missing"));
            definesAcrossFiles(root.resolve("across"));
            lineCountAndCrlf(root.resolve("lines"));
            scannerSeesOneBranch(root.resolve("scanner"));
        } finally {
            deleteTree(root);
        }
        System.out.println("ShaderIncludeConditionalsSelfTest: " + checks + " checks passed");
    }

    private static Path pack(Path dir, Map<String, String> files) throws IOException {
        for (Map.Entry<String, String> file : files.entrySet()) {
            Path target = dir.resolve("shaders").resolve(file.getKey());
            Files.createDirectories(target.getParent());
            Files.writeString(target, file.getValue());
        }
        return dir;
    }

    private static ShaderIncludeResolver.Result resolve(Path dir, String entry) {
        return ShaderIncludeResolver.resolve(dir, false, "shaders/" + entry);
    }

    /** The Photon pattern: an Iris-only branch next to the branch OptiFine takes. */
    private static void irisBranch(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.vsh", "#version 400 compatibility\n#if defined IS_IRIS && defined USE_SEPARATE\n#include \"/iris_only.glsl\"\n#else\n#include \"/common.glsl\"\n#endif\nvoid main() {}\n");
        files.put("common.glsl", "out vec2 uv;\n");
        // iris_only.glsl deliberately does not exist: the dead branch must not be an error.
        pack(dir, files);
        ShaderIncludeResolver.Result result = resolve(dir, "main.vsh");
        check(result.successful(), "a missing file in a dead branch is not an error: " + result.errors());
        check(result.includedFiles().equals(java.util.List.of("shaders/common.glsl")), "only the branch that is taken is included: " + result.includedFiles());
        check(result.source().contains("out vec2 uv;"), "the live branch's text is present");
        check(result.source().contains("#if defined IS_IRIS") && result.source().contains("#else") && result.source().contains("#endif"),
                "the conditional lines are kept for the compiler");

        // With IS_IRIS defined for real (as the pack itself might), the other branch is taken.
        Map<String, String> iris = new TreeMap<>();
        iris.put("main.vsh", "#define IS_IRIS\n#define USE_SEPARATE\n#if defined IS_IRIS && defined USE_SEPARATE\n#include \"/iris_only.glsl\"\n#else\n#include \"/common.glsl\"\n#endif\n");
        iris.put("iris_only.glsl", "out vec2 irisUv;\n");
        iris.put("common.glsl", "out vec2 uv;\n");
        Path other = pack(dir.resolveSibling("iris2"), iris);
        ShaderIncludeResolver.Result taken = resolve(other, "main.vsh");
        check(taken.successful() && taken.includedFiles().equals(java.util.List.of("shaders/iris_only.glsl")), "defines in the same file flip the decision: " + taken.includedFiles());
    }

    private static void definesDriveIncludes(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.fsh", "#include \"/settings.glsl\"\n#ifdef USE_FOG\n#include \"/fog.glsl\"\n#endif\n#ifndef USE_FOG\n#include \"/nofog.glsl\"\n#endif\n");
        files.put("settings.glsl", "#define USE_FOG\n");
        files.put("fog.glsl", "float fog;\n");
        pack(dir, files); // nofog.glsl missing on purpose
        ShaderIncludeResolver.Result result = resolve(dir, "main.fsh");
        check(result.successful(), "ifdef/ifndef pair with one side dead: " + result.errors());
        check(result.includedFiles().contains("shaders/fog.glsl") && !result.includedFiles().contains("shaders/nofog.glsl"), "define from an included file decides the later conditions");
    }

    private static void versionChecks(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.fsh", "#if MC_VERSION >= 11900\n#include \"/new.glsl\"\n#else\n#include \"/old.glsl\"\n#endif\n#if MC_VERSION < 11300\n#include \"/ancient.glsl\"\n#endif\n");
        files.put("new.glsl", "// new\n");
        pack(dir, files); // old.glsl and ancient.glsl missing on purpose
        ShaderIncludeResolver.Result result = resolve(dir, "main.fsh");
        check(result.successful() && result.includedFiles().equals(java.util.List.of("shaders/new.glsl")), "MC_VERSION 12001 picks the modern path: " + result.errors() + result.includedFiles());
    }

    private static void undecided(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.fsh", "#define F(x) x\n#if F(1)\n#include \"/a.glsl\"\n#else\n#include \"/b.glsl\"\n#endif\n#if 0\n#include \"/never.glsl\"\n#endif\n");
        files.put("a.glsl", "int a;\n");
        files.put("b.glsl", "int b;\n");
        pack(dir, files);
        ShaderIncludeResolver.Result result = resolve(dir, "main.fsh");
        check(result.successful() && result.includedFiles().containsAll(java.util.List.of("shaders/a.glsl", "shaders/b.glsl")),
                "an undecided condition expands both sides: " + result.includedFiles());
        check(!result.includedFiles().contains("shaders/never.glsl"), "a certain #if 0 inside still expands nothing");
    }

    private static void elifChain(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.fsh", "#define QUALITY 2\n#if QUALITY == 1\n#include \"/q1.glsl\"\n#elif QUALITY == 2\n#include \"/q2.glsl\"\n#elif QUALITY == 3\n#include \"/q3.glsl\"\n#else\n#include \"/qx.glsl\"\n#endif\n");
        files.put("q2.glsl", "int q2;\n");
        pack(dir, files);
        ShaderIncludeResolver.Result result = resolve(dir, "main.fsh");
        check(result.successful() && result.includedFiles().equals(java.util.List.of("shaders/q2.glsl")), "exactly one branch of an elif chain is expanded: " + result.includedFiles() + result.errors());
    }

    private static void activeMissingStillFails(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.fsh", "#if 1\n#include \"/nothere.glsl\"\n#endif\n");
        pack(dir, files);
        ShaderIncludeResolver.Result result = resolve(dir, "main.fsh");
        check(!result.successful() && result.errors().stream().anyMatch(e -> e.contains("Missing include")), "a missing file in a live branch is still an error");
        // And inside an undecided region it is an error as well (we cannot prove it is dead).
        Map<String, String> unknown = new TreeMap<>();
        unknown.put("main.fsh", "#if G(1)\n#include \"/nothere.glsl\"\n#endif\n");
        Path other = pack(dir.resolveSibling("missing2"), unknown);
        check(!resolve(other, "main.fsh").successful(), "a missing file in an undecided region is still reported");
    }

    private static void definesAcrossFiles(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.fsh", "#include \"/lib/a.glsl\"\n#include \"/lib/b.glsl\"\n#ifdef FROM_A\n#include \"/lib/after_a.glsl\"\n#endif\n#ifdef FROM_B\n#include \"/lib/after_b.glsl\"\n#endif\n");
        files.put("lib/a.glsl", "#define FROM_A\n#undef FROM_B\n");
        files.put("lib/b.glsl", "#ifdef FROM_A\n#define FROM_B\n#endif\n#if 0\n#define NEVER\n#endif\n");
        files.put("lib/after_a.glsl", "#ifdef NEVER\n#include \"/lib/missing.glsl\"\n#endif\n");
        files.put("lib/after_b.glsl", "int b;\n");
        pack(dir, files);
        ShaderIncludeResolver.Result result = resolve(dir, "main.fsh");
        check(result.successful(), "defines made in one included file are visible in the next: " + result.errors());
        check(result.includedFiles().contains("shaders/lib/after_a.glsl") && result.includedFiles().contains("shaders/lib/after_b.glsl"), "both guarded includes are expanded: " + result.includedFiles());
    }

    private static void lineCountAndCrlf(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.vsh", "a\r\n#if 0\r\n#include \"/dead.glsl\"\r\n#endif\r\nb\r\n");
        pack(dir, files);
        ShaderIncludeResolver.Result result = resolve(dir, "main.vsh");
        check(result.successful(), "CRLF source resolves");
        check(result.source().equals("a\r\n#if 0\r\n\r\n#endif\r\nb\r\n"), "the dead include becomes one empty CRLF line: " + result.source().replace("\r", "\\r").replace("\n", "|"));
        Map<String, String> continued = new TreeMap<>();
        continued.put("main.fsh", "#define SWITCH \\\n    1\n#if SWITCH == 1\n#include \"/yes.glsl\"\n#else\n#include \"/no.glsl\"\n#endif\n");
        continued.put("yes.glsl", "int yes;\n");
        Path other = pack(dir.resolveSibling("continued"), continued);
        ShaderIncludeResolver.Result joined = resolve(other, "main.fsh");
        check(joined.successful() && joined.includedFiles().equals(java.util.List.of("shaders/yes.glsl")), "a #define continued with a backslash is joined: " + joined.errors());
    }

    private static void scannerSeesOneBranch(Path dir) throws IOException {
        Map<String, String> files = new TreeMap<>();
        files.put("main.vsh", "#version 400 compatibility\n#if defined IS_IRIS\n#include \"/a.glsl\"\n#else\n#include \"/b.glsl\"\n#endif\n#include \"/guarded.glsl\"\n#include \"/guarded.glsl\"\n");
        files.put("a.glsl", "out vec2 uv;\nout vec3 tint;\n");
        files.put("b.glsl", "out vec2 uv;\nout vec3 tint;\n");
        files.put("guarded.glsl", "#ifndef GUARDED_GLSL\n#define GUARDED_GLSL\nout float shared_value;\n#endif\n");
        pack(dir, files);
        ShaderIncludeResolver.Result result = resolve(dir, "main.vsh");
        check(result.successful(), "resolves: " + result.errors());
        ShaderGlslInterfaceScanner.Summary summary = ShaderGlslInterfaceScanner.inspect(result.source());
        long uv = summary.outputs().stream().filter(d -> d.name().equals("uv")).count();
        long tint = summary.outputs().stream().filter(d -> d.name().equals("tint")).count();
        long shared = summary.outputs().stream().filter(d -> d.name().equals("shared_value")).count();
        check(uv == 1 && tint == 1, "the scanner sees each output once, not once per branch: uv=" + uv + " tint=" + tint);
        check(shared == 1, "a guarded include pulled in twice is one declaration: " + shared);
        // Fragment and vertex stages now agree, which is what the stage validator checks.
        String fragment = "#version 400 compatibility\n#if defined IS_IRIS\nin vec2 uv;\nin vec3 tint;\n#else\nin vec2 uv;\nin vec3 tint;\n#endif\nin float shared_value;\n";
        ShaderStageInterfaceValidator.Summary validated = ShaderStageInterfaceValidator.compare(summary, ShaderGlslInterfaceScanner.inspect(fragment));
        check(validated.compatibleByInventory() && validated.matched().size() == 3, "vertex and fragment interfaces match: " + validated.mismatches() + validated.matched());
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> { try { Files.delete(p); } catch (IOException ignored) { } });
        }
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
