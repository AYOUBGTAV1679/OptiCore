package dev.opticore.lang;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/** Static check of the en_us / ar_sa language files against each other and against the Java sources. Run from the repo root. */
public final class LangConsistencySelfTest {
    static int passed, failed;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL  " + n); } }

    static final Pattern PAIR = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"", Pattern.DOTALL);
    static final Pattern FMT = Pattern.compile("%(?:\\d+\\$)?[sd]");

    static Map<String, String> load(Path p, List<String> duplicates) throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        Matcher mt = PAIR.matcher(Files.readString(p, StandardCharsets.UTF_8));
        while (mt.find()) if (m.put(mt.group(1), mt.group(2)) != null) duplicates.add(mt.group(1));
        return m;
    }
    static int placeholders(String s) { Matcher m = FMT.matcher(s); int n = 0; while (m.find()) n++; return n; }

    public static void main(String[] a) throws IOException {
        Path dir = Path.of("src/main/resources/assets/opticore/lang");
        List<String> dupEn = new ArrayList<>(), dupAr = new ArrayList<>();
        Map<String, String> en = load(dir.resolve("en_us.json"), dupEn), ar = load(dir.resolve("ar_sa.json"), dupAr);

        check("en_us has entries", en.size() > 50);
        check("no duplicate keys in en_us " + dupEn, dupEn.isEmpty());
        check("no duplicate keys in ar_sa " + dupAr, dupAr.isEmpty());

        Set<String> missingAr = new TreeSet<>(en.keySet()); missingAr.removeAll(ar.keySet());
        Set<String> extraAr = new TreeSet<>(ar.keySet()); extraAr.removeAll(en.keySet());
        check("every English key has an Arabic translation, missing: " + missingAr, missingAr.isEmpty());
        check("no Arabic-only keys: " + extraAr, extraAr.isEmpty());

        List<String> badFmt = new ArrayList<>(), blank = new ArrayList<>();
        for (var e : en.entrySet()) {
            String v = ar.get(e.getKey());
            if (v == null) continue;
            if (e.getValue().isBlank() || v.isBlank()) blank.add(e.getKey());
            if (placeholders(e.getValue()) != placeholders(v)) badFmt.add(e.getKey());
        }
        check("no blank values: " + blank, blank.isEmpty());
        check("placeholder counts match between languages: " + badFmt, badFmt.isEmpty());

        Pattern use = Pattern.compile("translatable\\(\\s*\"([^\"]+)\"");
        Set<String> used = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher m = use.matcher(Files.readString(p, StandardCharsets.UTF_8));
                while (m.find()) used.add(m.group(1));
            }
        }
        Set<String> notInEn = new TreeSet<>(used); notInEn.removeAll(en.keySet());
        Set<String> notInAr = new TreeSet<>(used); notInAr.removeAll(ar.keySet());
        check("every key used with translatable() exists in en_us: " + notInEn, notInEn.isEmpty());
        check("every key used with translatable() exists in ar_sa: " + notInAr, notInAr.isEmpty());
        check("sources reference translation keys", used.size() > 30);

        // informational only
        long sameText = en.entrySet().stream().filter(e -> e.getValue().equals(ar.get(e.getKey()))).count();
        Set<String> unused = new TreeSet<>(en.keySet()); unused.removeAll(used);
        System.out.println("info: keys=" + en.size() + ", referenced via literal translatable()=" + used.size()
                + ", Arabic text identical to English=" + sameText + ", keys not referenced by a literal call=" + unused.size()
                + " (keybinding/category keys and dynamically built keys are expected here)");
        System.out.println("LangConsistencySelfTest: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
