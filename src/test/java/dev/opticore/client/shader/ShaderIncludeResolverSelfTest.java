package dev.opticore.client.shader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class ShaderIncludeResolverSelfTest {
    private ShaderIncludeResolverSelfTest() {}
    public static void main(String[] args) throws Exception {
        Path folder = Files.createTempDirectory("opticore-include");
        Path shaders = Files.createDirectories(folder.resolve("shaders/lib"));
        Files.writeString(folder.resolve("shaders/main.fsh"),
                "#version 150\n#include \"lib/common.glsl\"\nvoid main() {}\n");
        Files.writeString(shaders.resolve("common.glsl"), "vec3 helper() { return vec3(1.0); }\n");
        ShaderIncludeResolver.Result folderResult =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(folderResult.successful(), "folder include resolves");
        check(folderResult.source().contains("vec3 helper()"), "included source is expanded");
        check(folderResult.includedFiles().contains("shaders/lib/common.glsl"), "include is tracked");

        Files.writeString(folder.resolve("shaders/main.fsh"),
                "\uFEFF#version 150\n#include \"lib/common.glsl\"\nvoid main() {}\n");
        ShaderIncludeResolver.Result bom =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(bom.successful() && !bom.source().startsWith("\uFEFF")
                        && bom.source().startsWith("#version 150"),
                "UTF-8 BOM is removed before GLSL processing");

        Files.writeString(folder.resolve("shaders/main.fsh"),
                "#version 150\r\n#include \"lib/common.glsl\"\r\nvoid main() {}\r\n");
        ShaderIncludeResolver.Result crlf =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(crlf.successful() && crlf.source().contains("vec3 helper()"),
                "CRLF include directive resolves");

        // The included file intentionally has no final newline. The directive's
        // own newline must still separate it from the following GLSL statement.
        Files.writeString(shaders.resolve("common.glsl"), "float noFinalNewline = 1.0;");
        Files.writeString(folder.resolve("shaders/main.fsh"),
                "#include \"lib/common.glsl\"\nvoid main() {}");
        ShaderIncludeResolver.Result missingFinalNewline =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(missingFinalNewline.successful()
                        && missingFinalNewline.source().contains("float noFinalNewline = 1.0;\nvoid main()"),
                "include directive newline is preserved when included file has no final newline");

        // Earlier checks overwrote common.glsl; restore the fixture this check asserts on.
        Files.writeString(shaders.resolve("common.glsl"), "vec3 helper() { return vec3(1.0); }\n");
        Files.writeString(folder.resolve("shaders/main.fsh"),
                "#include \"shaders/lib/common.glsl\"\nvoid main() {}\n");
        ShaderIncludeResolver.Result rooted =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(rooted.successful() && rooted.source().contains("vec3 helper()"),
                "pack-root shaders include resolves");

        Path nestedProgram = Files.createDirectories(folder.resolve("shaders/program"));
        Files.writeString(nestedProgram.resolve("composite.fsh"),
                "#include \"../lib/common.glsl\"\nvoid main() {}\n");
        Files.writeString(shaders.resolve("common.glsl"), "float parentRelative = 1.0;\n");
        ShaderIncludeResolver.Result parentRelative =
                ShaderIncludeResolver.resolve(folder, false, "shaders/program/composite.fsh");
        check(parentRelative.successful() && parentRelative.source().contains("parentRelative"),
                "parent-relative include resolves while remaining inside shaders root");

        // The parent-relative check above replaced common.glsl; restore it for this assertion.
        Files.writeString(shaders.resolve("common.glsl"), "vec3 helper() { return vec3(1.0); }\n");
        Files.writeString(folder.resolve("shaders/main.fsh"),
                "#include \"/lib/common.glsl\" /* shared shader helpers */\nvoid main() {}\n");
        ShaderIncludeResolver.Result optifineRooted =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(optifineRooted.successful() && optifineRooted.source().contains("vec3 helper()")
                        && optifineRooted.includedFiles().contains("shaders/lib/common.glsl"),
                "OptiFine-style leading-slash include resolves from shaders root");

        Files.writeString(shaders.resolve("common.glsl"), "#include \"nested.glsl\"\n");
        Files.writeString(shaders.resolve("nested.glsl"), "float nestedValue = 1.0;\n");
        ShaderIncludeResolver.Result nested =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(nested.successful() && nested.source().contains("nestedValue"), "nested include resolves");

        Files.writeString(shaders.resolve("common.glsl"), "#include \"nested.glsl\"\n");
        Files.writeString(shaders.resolve("nested.glsl"), "#include \"common.glsl\"\n");
        ShaderIncludeResolver.Result cycle =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(!cycle.successful() && cycle.errors().stream().anyMatch(e -> e.contains("cycle")),
                "include cycles are rejected");

        Files.writeString(folder.resolve("shaders/main.fsh"),
                "#include \"../../outside.glsl\"\nvoid main() {}\n");
        ShaderIncludeResolver.Result traversal =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(!traversal.successful(), "path traversal is rejected");

        Files.writeString(folder.resolve("shaders/main.fsh"),
                "#include \"//outside.glsl\"\nvoid main() {}\n");
        ShaderIncludeResolver.Result doubleSlash =
                ShaderIncludeResolver.resolve(folder, false, "shaders/main.fsh");
        check(!doubleSlash.successful(), "double-leading-slash include is rejected");

        Path outside = Files.createTempDirectory("opticore-include-outside");
        Files.writeString(outside.resolve("escape.glsl"), "float escaped = 1.0;\\n");
        Path linkedPack = Files.createTempDirectory("opticore-include-linked");
        try {
            Files.createSymbolicLink(linkedPack.resolve("shaders"), outside);
            ShaderIncludeResolver.Result linkedRoot = ShaderIncludeResolver.resolve(
                    linkedPack, false, "shaders/escape.glsl");
            check(!linkedRoot.successful(), "symlinked shaders root is rejected");
        } catch (UnsupportedOperationException | java.io.IOException | SecurityException ignored) {
        } finally {
            Files.deleteIfExists(linkedPack.resolve("shaders"));
            Files.deleteIfExists(linkedPack);
            Files.deleteIfExists(outside.resolve("escape.glsl"));
            Files.deleteIfExists(outside);
        }

        Path zipPath = Files.createTempFile("opticore-include", ".zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            add(zip, "shaders/main.fsh", "#include \"/lib/common.glsl\"\nvoid main() {}\n");
            add(zip, "shaders/lib/common.glsl", "vec3 zipHelper() { return vec3(0.0); }\n");
        }
        ShaderIncludeResolver.Result zipResult =
                ShaderIncludeResolver.resolve(zipPath, true, "shaders/main.fsh");
        check(zipResult.successful() && zipResult.source().contains("zipHelper"),
                "ZIP OptiFine-style rooted include resolves");

        try (var paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
        Files.deleteIfExists(zipPath);
        System.out.println("ShaderIncludeResolverSelfTest: 13 checks passed");
    }
    private static void add(ZipOutputStream zip, String name, String source) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(source.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
    }
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
}
