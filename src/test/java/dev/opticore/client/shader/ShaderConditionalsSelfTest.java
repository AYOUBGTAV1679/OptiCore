package dev.opticore.client.shader;

import dev.opticore.client.shader.ShaderConditionals.Tri;

import java.util.HashMap;
import java.util.Map;

/** Expression evaluation, branch selection, three-valued propagation and inactive-text stripping. */
public final class ShaderConditionalsSelfTest {
    private static int checks;

    public static void main(String[] args) {
        expressions();
        branches();
        unknowns();
        defines();
        stripping();
        robustness();
        System.out.println("ShaderConditionalsSelfTest: " + checks + " checks passed");
    }

    private static ShaderConditionals fresh(String... defines) {
        Map<String, String> macros = new HashMap<>(ShaderConditionals.defaultMacros());
        for (String define : defines) {
            int space = define.indexOf(' ');
            macros.put(space < 0 ? define : define.substring(0, space), space < 0 ? "" : define.substring(space + 1));
        }
        return new ShaderConditionals(macros);
    }

    private static void expect(String expression, Tri expected, String... defines) {
        Tri actual = fresh(defines).evaluate(expression);
        check(actual == expected, "'" + expression + "' -> " + actual + ", expected " + expected);
    }

    private static void expressions() {
        expect("1", Tri.TRUE); expect("0", Tri.FALSE); expect("42", Tri.TRUE);
        expect("1 && 0", Tri.FALSE); expect("1 && 1", Tri.TRUE); expect("0 || 0", Tri.FALSE); expect("1 || 0", Tri.TRUE);
        expect("!0", Tri.TRUE); expect("!1", Tri.FALSE); expect("!!5", Tri.TRUE); expect("~0 != 0", Tri.TRUE);
        expect("2 + 3 == 5", Tri.TRUE); expect("1 + 2 * 3 == 7", Tri.TRUE); expect("(1 + 2) * 3 == 9", Tri.TRUE);
        expect("10 / 3 == 3", Tri.TRUE); expect("10 % 3 == 1", Tri.TRUE); expect("-1 < 0", Tri.TRUE); expect("3 - 5 == -2", Tri.TRUE);
        expect("1 << 4 == 16", Tri.TRUE); expect("256 >> 4 == 16", Tri.TRUE); expect("0x10 == 16", Tri.TRUE); expect("0xFFu == 255", Tri.TRUE);
        expect("010 == 8", Tri.TRUE); expect("7 & 3", Tri.TRUE); expect("4 & 3", Tri.FALSE); expect("4 | 3", Tri.TRUE); expect("5 ^ 5", Tri.FALSE);
        expect("5 > 3 && 2 <= 2 && 3 >= 3 && 1 < 2", Tri.TRUE); expect("5 < 3 || 2 > 2", Tri.FALSE);
        expect("1 ? 0 : 1", Tri.FALSE); expect("0 ? 0 : 1", Tri.TRUE); expect("(1 ? 2 : 3) == 2", Tri.TRUE);
        // Precedence that is easy to get wrong: == binds tighter than &, && tighter than ||.
        expect("1 | 0 && 0", Tri.FALSE); expect("1 | 0 || 0", Tri.TRUE); expect("1 || 0 && 0", Tri.TRUE); expect("(1 || 0) && 0", Tri.FALSE);
        expect("3 == 3 & 1", Tri.TRUE); expect("1 + 1 << 2 == 8", Tri.TRUE);
        // Undefined identifiers are 0.
        expect("FOO", Tri.FALSE); expect("FOO == 0", Tri.TRUE); expect("!FOO", Tri.TRUE); expect("FOO + 1 == 1", Tri.TRUE);
        // defined in both forms.
        expect("defined FOO", Tri.TRUE, "FOO"); expect("defined(FOO)", Tri.TRUE, "FOO"); expect("defined ( FOO )", Tri.TRUE, "FOO");
        expect("defined BAR", Tri.FALSE, "FOO"); expect("!defined(BAR)", Tri.TRUE, "FOO");
        expect("defined FOO && FOO >= 2", Tri.TRUE, "FOO 3"); expect("defined(FOO) && !defined(BAR) && FOO == 3", Tri.TRUE, "FOO 3");
        // Standard macros.
        expect("MC_VERSION >= 11900", Tri.TRUE); expect("MC_VERSION < 11300", Tri.FALSE); expect("defined MC_OS_WINDOWS", Tri.TRUE);
        expect("MC_GL_VERSION >= 330 && MC_GLSL_VERSION >= 330", Tri.TRUE);
        // Macro chains and bodies that are expressions.
        expect("A == 3", Tri.TRUE, "A B", "B 3"); expect("A", Tri.TRUE, "A (1+1)"); expect("A * 2 == 8", Tri.TRUE, "A (2+2)");
        expect("A", Tri.UNKNOWN, "A B", "B A");     // cycle: never loops forever
        expect("A", Tri.UNKNOWN, "A");               // empty body: not a number
        // Comments inside directives.
        expect("1 /* because */ && 1 // and so on", Tri.TRUE);
        checks += 0;
    }

    private static void unknowns() {
        expect("1.0", Tri.UNKNOWN); expect("0.5 > 0.1", Tri.UNKNOWN); expect("MC_RENDER_QUALITY > 0", Tri.UNKNOWN);
        expect("F(1)", Tri.UNKNOWN, "F(x) x"); expect("1 +", Tri.UNKNOWN); expect("((", Tri.UNKNOWN); expect("", Tri.UNKNOWN);
        expect("1 2", Tri.UNKNOWN); expect("defined", Tri.UNKNOWN); expect("1 ? 2", Tri.UNKNOWN); expect("@", Tri.UNKNOWN);
        expect("1 / 0", Tri.UNKNOWN); expect("5 % 0", Tri.UNKNOWN); expect("1 << 99", Tri.UNKNOWN);
        // A known side still decides && and ||.
        expect("0 && (1 / 0)", Tri.FALSE); expect("1 || (1 / 0)", Tri.TRUE); expect("(1 / 0) && 0", Tri.FALSE); expect("(1 / 0) || 1", Tri.TRUE);
        expect("(1 / 0) && 1", Tri.UNKNOWN); expect("(1 / 0) || 0", Tri.UNKNOWN); expect("!(1 / 0)", Tri.UNKNOWN);
        // Tri-valued logic.
        check(Tri.and(Tri.TRUE, Tri.UNKNOWN) == Tri.UNKNOWN && Tri.and(Tri.FALSE, Tri.UNKNOWN) == Tri.FALSE
                && Tri.or(Tri.TRUE, Tri.UNKNOWN) == Tri.TRUE && Tri.or(Tri.FALSE, Tri.UNKNOWN) == Tri.UNKNOWN
                && Tri.UNKNOWN.not() == Tri.UNKNOWN, "tri-valued and/or/not");
    }

    private static Tri after(ShaderConditionals c, String line) {
        c.accept(line);
        return c.current();
    }

    private static void branches() {
        ShaderConditionals c = fresh();
        check(c.current() == Tri.TRUE, "outside any block the text is active");
        check(after(c, "#ifdef X") == Tri.FALSE, "ifdef of an undefined macro");
        check(after(c, "#else") == Tri.TRUE, "else of a false ifdef");
        check(after(c, "#endif") == Tri.TRUE, "endif returns to active");

        c = fresh();
        check(after(c, "#if 1") == Tri.TRUE, "if 1");
        check(after(c, "#if 0") == Tri.FALSE, "nested if 0");
        check(after(c, "#if 1") == Tri.FALSE, "an inner true branch inside a dead one stays dead");
        check(after(c, "#else") == Tri.FALSE, "else of that inner branch is dead too");
        check(after(c, "#endif") == Tri.FALSE, "closing the inner block returns to the dead one");
        check(after(c, "#else") == Tri.TRUE, "else of the false if 0");
        check(after(c, "#endif") == Tri.TRUE, "closing the outer block");
        check(after(c, "#endif") == Tri.TRUE, "closing the outermost block");

        // elif chain: exactly one branch is active.
        String[] chain = {"#if A == 1", "#elif A == 2", "#elif A == 3", "#else"};
        for (int a = 0; a <= 4; a++) {
            c = fresh("A " + a);
            boolean[] active = new boolean[4];
            for (int i = 0; i < chain.length; i++) active[i] = after(c, chain[i]) == Tri.TRUE;
            int expectedBranch = a >= 1 && a <= 3 ? a - 1 : 3;
            for (int i = 0; i < 4; i++) check(active[i] == (i == expectedBranch), "elif chain, A=" + a + " branch " + i);
        }
        c = fresh();
        check(after(c, "#if 1") == Tri.TRUE && after(c, "#elif 1") == Tri.FALSE && after(c, "#else") == Tri.FALSE,
                "once a branch was taken the later ones are dead");
        // Directive spelling variants.
        c = fresh("X");
        check(after(c, "  #  ifdef   X  ") == Tri.TRUE, "spaces around the directive");
        check(after(c, "#endif") == Tri.TRUE, "close");
        check(after(c, "#if(1)") == Tri.TRUE && after(c, "#endif") == Tri.TRUE, "no space before the parenthesis");
        check(after(c, "#ifdef\tX") == Tri.TRUE, "a tab separator");
        // Other directives are not handled here.
        c = fresh();
        check(!c.accept("#version 330 core") && !c.accept("#include \"a.glsl\"") && !c.accept("#extension GL_ARB_x : enable")
                && !c.accept("#pragma optimize(on)") && !c.accept("int x = 1;") && !c.accept(""), "only conditionals and define/undef are handled");
        check(c.accept("#define Q 1") && c.accept("#undef Q") && c.accept("#if 1") && c.accept("#endif"), "handled directives report true");
    }

    private static void defines() {
        ShaderConditionals c = fresh();
        c.accept("#define FEATURE 1");
        check(after(c, "#if FEATURE") == Tri.TRUE, "a define feeds a later #if"); c.accept("#endif");
        c.accept("#define FEATURE 2");
        check(after(c, "#if FEATURE == 2") == Tri.TRUE, "redefinition replaces the value"); c.accept("#endif");
        c.accept("#undef FEATURE");
        check(after(c, "#ifdef FEATURE") == Tri.FALSE, "undef removes it"); c.accept("#endif");

        // Defines in a dead branch never happen.
        c = fresh();
        c.accept("#if 0"); c.accept("#define HIDDEN"); c.accept("#endif");
        check(after(c, "#ifdef HIDDEN") == Tri.FALSE, "a define in a dead branch is ignored");

        // A define in an undecided branch makes the macro 'maybe defined'.
        c = fresh();
        c.accept("#if F(1)"); c.accept("#define MAYBE 1"); c.accept("#endif");
        check(after(c, "#ifdef MAYBE") == Tri.UNKNOWN, "maybe-defined macro: ifdef is unknown"); c.accept("#endif");
        check(after(c, "#if MAYBE") == Tri.UNKNOWN, "maybe-defined macro: value is unknown"); c.accept("#endif");
        check(after(c, "#ifndef MAYBE") == Tri.UNKNOWN, "maybe-defined macro: ifndef is unknown"); c.accept("#endif");
        // An undef in an undecided branch makes an existing macro uncertain.
        c = fresh("KEEP 1");
        c.accept("#if F(1)"); c.accept("#undef KEEP"); c.accept("#endif");
        check(after(c, "#ifdef KEEP") == Tri.UNKNOWN, "undef in an undecided branch leaves the macro uncertain");

        // Include guards: the second pass through the same file is dead.
        c = fresh();
        check(after(c, "#ifndef GUARD_H") == Tri.TRUE, "first include is active");
        c.accept("#define GUARD_H"); c.accept("#endif");
        check(after(c, "#ifndef GUARD_H") == Tri.FALSE, "second include is dead");

        // Function-like macros are known to exist but their value is not evaluated.
        c = fresh();
        c.accept("#define SQR(x) ((x)*(x))");
        check(after(c, "#ifdef SQR") == Tri.TRUE, "function-like macro is defined"); c.accept("#endif");
        check(after(c, "#if SQR(2) == 4") == Tri.UNKNOWN, "but its expansion is not evaluated"); c.accept("#endif");
        // Unknown conditions: both sides stay visible.
        c = fresh();
        check(after(c, "#if F(1)") == Tri.UNKNOWN && after(c, "#else") == Tri.UNKNOWN && after(c, "#if 0") == Tri.FALSE
                && after(c, "#endif") == Tri.UNKNOWN, "unknown if/else; a certain 0 inside is still dead");
    }

    private static void stripping() {
        Map<String, String> none = ShaderConditionals.defaultMacros();
        String text = "#version 330\nint a;\n#if 0\nint dead;\n#else\nint live;\n#endif\nint b;\n";
        String stripped = ShaderConditionals.stripInactive(text, none);
        check(stripped.equals("#version 330\nint a;\n#if 0\n\n#else\nint live;\n#endif\nint b;\n"), "dead lines are blanked: " + stripped.replace("\n", "|"));
        check(stripped.split("\n", -1).length == text.split("\n", -1).length, "line count is unchanged");
        // The Photon pattern: the same declaration in both branches of an if/else.
        String both = "#if defined IS_IRIS\nin vec2 uv;\n#else\nin vec2 uv;\n#endif\n";
        String once = ShaderConditionals.stripInactive(both, none);
        check(once.indexOf("in vec2 uv;") == once.lastIndexOf("in vec2 uv;") && once.contains("in vec2 uv;"), "exactly one of the two declarations survives");
        // A twice-included guarded file.
        String twice = "#ifndef G\n#define G\nin float f;\n#endif\n#ifndef G\n#define G\nin float f;\n#endif\n";
        String guarded = ShaderConditionals.stripInactive(twice, none);
        check(guarded.indexOf("in float f;") == guarded.lastIndexOf("in float f;") && guarded.contains("in float f;"), "the second guarded copy is blanked");
        // Unknown regions are kept in full.
        String unknown = "#if F(1)\nint a;\n#else\nint b;\n#endif\n";
        check(ShaderConditionals.stripInactive(unknown, none).equals(unknown), "undecided regions are left untouched");
        // CRLF endings and a missing final newline.
        String crlf = "#if 0\r\ndead\r\n#endif\r\nlive";
        check(ShaderConditionals.stripInactive(crlf, none).equals("#if 0\r\n\r\n#endif\r\nlive"), "CRLF is preserved");
        // Backslash continuations on a directive.
        String continued = "#define LONG \\\n  1\n#if LONG == 1\nyes\n#else\nno\n#endif\n";
        String c2 = ShaderConditionals.stripInactive(continued, none);
        check(c2.contains("yes") && !c2.contains("no\n#endif"), "a continued #define is joined: " + c2.replace("\n", "|"));
        check(ShaderConditionals.stripInactive("", none).isEmpty() && ShaderConditionals.stripInactive("plain", none).equals("plain"), "trivial inputs");
    }

    private static void robustness() {
        ShaderConditionals c = fresh();
        c.accept("#endif"); c.accept("#else"); c.accept("#elif 1");
        check(c.current() == Tri.TRUE, "stray endif/else/elif are ignored");
        for (int i = 0; i < 1000; i++) c.accept("#if 1");
        check(c.current() == Tri.TRUE, "very deep nesting does not crash");
        for (int i = 0; i < 1100; i++) c.accept("#endif");
        check(c.current() == Tri.TRUE, "unbalanced closes are tolerated");
        StringBuilder deep = new StringBuilder("1");
        for (int i = 0; i < 2000; i++) deep.insert(0, "(").append(")");
        Tri result = fresh().evaluate(deep.toString());
        check(result == Tri.UNKNOWN, "pathologically nested parentheses are unknown, not a stack overflow");
        StringBuilder bangs = new StringBuilder("1");
        for (int i = 0; i < 100000; i++) bangs.insert(0, '!');
        check(fresh().evaluate(bangs.toString()) == Tri.UNKNOWN, "a hundred thousand unary operators are unknown, not a stack overflow");
        StringBuilder ternaries = new StringBuilder("1");
        for (int i = 0; i < 5000; i++) ternaries.insert(0, "1 ? ").append(" : 0");
        check(fresh().evaluate(ternaries.toString()) == Tri.UNKNOWN, "deep ternaries are unknown, not a stack overflow");
        StringBuilder reasonable = new StringBuilder("1");
        for (int i = 0; i < 30; i++) reasonable.insert(0, "(").append(")");
        check(fresh().evaluate(reasonable.toString()) == Tri.TRUE, "ordinary nesting still evaluates");
        check(fresh().evaluate("9999999999999999999999") == Tri.UNKNOWN, "a number that does not fit is unknown");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
