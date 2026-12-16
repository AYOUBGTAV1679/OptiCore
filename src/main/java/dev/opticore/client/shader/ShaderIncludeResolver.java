package dev.opticore.client.shader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Bounded include expander for shader sources. It deliberately accepts only
 * safe paths inside the pack's shaders directory and never extracts archives.
 *
 * <p>Preprocessor conditionals are evaluated while expanding (see {@link ShaderConditionals}): an {@code #include} inside a
 * branch that is certainly not compiled is not expanded and is replaced by an empty line, so
 * {@code #if defined IS_IRIS / #include "a" / #else / #include "b" / #endif} expands only the branch a compiler would take
 * (OptiFine does not define IS_IRIS), and a missing file in a dead branch is not an error. When a condition cannot be decided
 * both branches are expanded, as before. The conditional lines themselves are kept, so the compiler still makes the real
 * decision. Decisions use OptiFine's standard macros for Minecraft 1.20.1 and the pack's own defines, not the user's
 * option overrides.</p>
 */
public final class ShaderIncludeResolver {
    private static final int MAX_DEPTH = 16;
    private static final int MAX_FILES = 256;
    private static final int MAX_SOURCE_BYTES = 512 * 1024;
    private static final int MAX_TOTAL_BYTES = 4 * 1024 * 1024;
    private static final Pattern INCLUDE = Pattern.compile(
            "^[ \\t]*#[ \\t]*include[ \\t]+[<\\\"]([^>\\\"]+)[>\\\"][ \\t]*(?:(?://.*)|(?:/\\*.*?\\*/))?$");
    private ShaderIncludeResolver() {}

    public record Result(String source, List<String> includedFiles, List<String> errors,
                         boolean truncated) {
        public Result {
            includedFiles = List.copyOf(includedFiles);
            errors = List.copyOf(errors);
        }
        public boolean successful() { return errors.isEmpty() && !truncated; }
    }

    public static Result resolve(Path pack, boolean archive, String entryName) {
        if (pack == null || !safePackPath(entryName))
            return new Result("", List.of(), List.of("Invalid shader entry path"), false);
        try {
            Resolver resolver = new Resolver(pack, archive);
            String expanded = resolver.expand(entryName, 0);
            return new Result(expanded, resolver.included, resolver.errors, resolver.truncated);
        } catch (IOException | SecurityException ex) {
            return new Result("", List.of(), List.of("Unable to read shader source"), false);
        }
    }

    private static boolean safePackPath(String name) {
        return name != null && name.startsWith("shaders/") && ShaderPackArchiveValidator.isSafeEntryName(name);
    }

    private static final class Resolver {
        private final Path pack;
        private final boolean archive;
        private final Deque<String> stack = new ArrayDeque<>();
        private final Set<String> seen = new HashSet<>();
        private final List<String> included = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();
        private int totalBytes;
        private boolean truncated;
        /** One macro table for the whole translation unit: defines in an included file affect conditions after it. */
        private final ShaderConditionals conditionals = new ShaderConditionals(ShaderConditionals.defaultMacros());

        private Resolver(Path pack, boolean archive) {
            this.pack = pack.toAbsolutePath().normalize();
            this.archive = archive;
        }

        private String expand(String name, int depth) throws IOException {
            if (depth > MAX_DEPTH) { fail("Include depth limit exceeded"); return ""; }
            if (!safePackPath(name)) { fail("Unsafe include path: " + name); return ""; }
            if (stack.contains(name)) { fail("Include cycle: " + name); return ""; }
            if (!seen.contains(name) && seen.size() >= MAX_FILES) {
                truncated = true; fail("Include file limit exceeded"); return "";
            }
            byte[] bytes = read(name);
            if (bytes == null) { fail("Missing include: " + name); return ""; }
            if (bytes.length > MAX_SOURCE_BYTES || bytes.length > MAX_TOTAL_BYTES - totalBytes) {
                truncated = true; fail("Shader source byte limit exceeded"); return "";
            }
            totalBytes += bytes.length;
            seen.add(name);
            if (depth > 0 && !included.contains(name)) included.add(name);
            String source = new String(bytes, StandardCharsets.UTF_8);
            if (!source.isEmpty() && source.charAt(0) == '\uFEFF') source = source.substring(1);
            StringBuilder output = new StringBuilder(source.length());
            stack.push(name);
            try {
                String[] lines = source.split("(?<=\\n)", -1);
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i];
                    String body = ShaderConditionals.trimEol(line);
                    Matcher matcher = INCLUDE.matcher(body);
                    if (!matcher.matches()) {
                        if (ShaderConditionals.isDirective(body)) {
                            // Join backslash continuations so a multi-line #define or #if is seen as one directive.
                            StringBuilder logical = new StringBuilder(body);
                            output.append(line);
                            while (logical.length() > 0 && logical.charAt(logical.length() - 1) == '\\' && i + 1 < lines.length) {
                                logical.setLength(logical.length() - 1);
                                i++;
                                output.append(lines[i]);
                                logical.append(ShaderConditionals.trimEol(lines[i]));
                            }
                            conditionals.accept(logical.toString());
                        } else {
                            output.append(line);
                        }
                        continue;
                    }
                    String lineEnding = line.endsWith("\r\n") ? "\r\n" : line.endsWith("\n") ? "\n" : "";
                    if (conditionals.current() == ShaderConditionals.Tri.FALSE) {
                        output.append(lineEnding); // an include in a dead branch: keep the line count, expand nothing
                        continue;
                    }
                    String target = resolveName(name, matcher.group(1));
                    if (target == null) {
                        fail("Unsafe include reference in " + name + ": " + matcher.group(1));
                        output.append('\n');
                    } else {
                        String expanded = expand(target, depth + 1);
                        output.append(expanded);
                        // Preserve the include directive's line ending. In particular, an
                        // included file without a trailing newline must not merge its final
                        // token with the source line that follows the directive.
                        if (!lineEnding.isEmpty() && output.length() > 0
                                && output.charAt(output.length() - 1) != '\n') {
                            output.append(lineEnding);
                        }
                    }
                    if (truncated) break;
                }
            } finally {
                stack.pop();
            }
            return output.toString();
        }

        private byte[] read(String name) throws IOException {
            if (archive) {
                try (ZipFile zip = new ZipFile(pack.toFile())) {
                    ZipEntry entry = zip.getEntry(name);
                    if (entry == null || entry.isDirectory() || !ShaderPackArchiveValidator.isSafeEntryName(entry.getName())
                            || entry.getSize() < 0 || entry.getSize() > MAX_SOURCE_BYTES) return null;
                    try (var in = zip.getInputStream(entry)) { return readBounded(in, MAX_SOURCE_BYTES); }
                }
            }
            Path root = pack.resolve("shaders").normalize();
            Path target = pack.resolve(name).normalize();
            if (!Files.isDirectory(pack, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(pack)
                    || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(root)
                    || !target.startsWith(root)
                    || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) return null;
            Path current = root;
            Path relative = root.relativize(target);
            for (Path part : relative) {
                current = current.resolve(part);
                if (Files.isSymbolicLink(current)) return null;
            }
            long size = Files.size(target);
            if (size > MAX_SOURCE_BYTES) return null;
            try (var in = Files.newInputStream(target)) { return readBounded(in, MAX_SOURCE_BYTES); }
        }

        private static byte[] readBounded(java.io.InputStream in, int max) throws IOException {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (out.size() + count > max) throw new IOException("Source too large");
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        }

        private static String resolveName(String including, String requested) {
            if (requested.isBlank() || requested.indexOf((char) 92) >= 0
                    || requested.indexOf((char) 0) >= 0 || requested.matches("^[A-Za-z]:.*")) return null;

            // OptiFine packs use both root-relative paths (/lib/...) and
            // parent-relative paths (../lib/...) from nested shader programs.
            // Normalize lexically, but never permit a path to leave shaders/.
            String combined;
            if (requested.startsWith("/")) {
                if (requested.startsWith("//")) return null;
                combined = "shaders/" + requested.substring(1);
            } else if (requested.startsWith("shaders/")) {
                combined = requested;
            } else {
                String parent = including.substring(0, including.lastIndexOf('/') + 1);
                combined = parent + requested;
            }

            Deque<String> segments = new ArrayDeque<>();
            for (String segment : combined.split("/")) {
                if (segment.isEmpty() || segment.equals(".")) continue;
                if (segment.equals("..")) {
                    if (segments.size() <= 1) return null;
                    segments.removeLast();
                } else {
                    segments.addLast(segment);
                }
            }
            String normalized = String.join("/", segments);
            return safePackPath(normalized) ? normalized : null;
        }

        private void fail(String message) { errors.add(message); }
    }
}
