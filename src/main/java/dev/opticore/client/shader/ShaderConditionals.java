package dev.opticore.client.shader;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Evaluates GLSL preprocessor conditionals ({@code #if/#ifdef/#ifndef/#elif/#else/#endif}) together with the
 * {@code #define}/{@code #undef} lines that feed them, so shader sources can be expanded and scanned the way a compiler
 * would see them. Pure text logic, no Minecraft or GL.
 *
 * <p>Results are three-valued. {@link Tri#UNKNOWN} means "cannot be decided here" (a function-like macro, a floating-point
 * value, a macro defined only in an undecided branch, a malformed expression...). Callers must treat unknown like active:
 * that keeps the old behaviour of seeing both sides, and only ever drops text that is certainly dead. Undefined
 * identifiers in an {@code #if} are 0, as in C and desktop GLSL.</p>
 */
final class ShaderConditionals {
    enum Tri {
        TRUE, FALSE, UNKNOWN;

        static Tri of(boolean value) { return value ? TRUE : FALSE; }
        Tri not() { return this == TRUE ? FALSE : this == FALSE ? TRUE : UNKNOWN; }
        static Tri and(Tri a, Tri b) {
            if (a == FALSE || b == FALSE) return FALSE;
            return a == TRUE && b == TRUE ? TRUE : UNKNOWN;
        }
        static Tri or(Tri a, Tri b) {
            if (a == TRUE || b == TRUE) return TRUE;
            return a == FALSE && b == FALSE ? FALSE : UNKNOWN;
        }
    }

    /** body == null means the value is not known (defined in an undecided region). */
    private record Macro(String body, boolean maybeDefined, boolean functionLike) {}

    private static final class Frame {
        final Tri parent;
        Tri priorAny;
        Tri effective;
        Frame(Tri parent) { this.parent = parent; }
    }

    private static final int MAX_FRAMES = 256;
    private static final int MAX_MACRO_DEPTH = 16;
    /** Deepest nesting of parentheses, ternaries and unary operators in one expression; deeper is treated as unknown. */
    private static final int MAX_NESTING = 64;

    private final Map<String, Macro> macros = new HashMap<>();
    private final Deque<Frame> frames = new ArrayDeque<>();

    ShaderConditionals(Map<String, String> predefined) {
        for (Map.Entry<String, String> entry : predefined.entrySet()) {
            macros.put(entry.getKey(), new Macro(entry.getValue() == null ? "" : entry.getValue(), false, false));
        }
    }

    /** Whether the text at the current position is compiled: TRUE, FALSE (certainly dead) or UNKNOWN. */
    Tri current() { return frames.isEmpty() ? Tri.TRUE : frames.peek().effective; }

    /**
     * Applies one logical directive line (continuations already joined). Returns true when the line was a conditional,
     * {@code #define} or {@code #undef}; other directives and ordinary text return false and change nothing.
     */
    boolean accept(String logicalLine) {
        String line = stripComments(logicalLine).strip();
        if (line.isEmpty() || line.charAt(0) != '#') return false;
        int i = 1;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        int start = i;
        while (i < line.length() && Character.isLetter(line.charAt(i))) i++;
        String keyword = line.substring(start, i);
        String rest = line.substring(i).strip();
        switch (keyword) {
            case "if" -> { push(evaluate(rest)); return true; }
            case "ifdef" -> { push(definedTri(firstIdentifier(rest))); return true; }
            case "ifndef" -> { push(definedTri(firstIdentifier(rest)).not()); return true; }
            case "elif" -> { elif(rest); return true; }
            case "else" -> { orElse(); return true; }
            case "endif" -> { if (!frames.isEmpty()) frames.pop(); return true; }
            case "define" -> { define(rest); return true; }
            case "undef" -> { undef(firstIdentifier(rest)); return true; }
            default -> { return false; }
        }
    }

    private void push(Tri condition) {
        if (frames.size() >= MAX_FRAMES) return; // absurdly deep nesting: stop tracking, never crash
        Frame frame = new Frame(current());
        frame.priorAny = condition;
        frame.effective = Tri.and(frame.parent, condition);
        frames.push(frame);
    }

    private void elif(String expression) {
        Frame frame = frames.peek();
        if (frame == null) return;
        Tri condition = evaluate(expression);
        Tri branch = Tri.and(frame.priorAny.not(), condition);
        frame.effective = Tri.and(frame.parent, branch);
        frame.priorAny = Tri.or(frame.priorAny, condition);
    }

    private void orElse() {
        Frame frame = frames.peek();
        if (frame == null) return;
        frame.effective = Tri.and(frame.parent, frame.priorAny.not());
        frame.priorAny = Tri.TRUE;
    }

    private void define(String rest) {
        Tri state = current();
        if (state == Tri.FALSE) return;
        int i = 0;
        while (i < rest.length() && isIdentifierPart(rest.charAt(i))) i++;
        if (i == 0) return;
        String name = rest.substring(0, i);
        boolean functionLike = i < rest.length() && rest.charAt(i) == '(';
        String body = rest.substring(i).strip();
        if (functionLike) {
            int close = body.indexOf(')');
            body = close < 0 ? "" : body.substring(close + 1).strip();
        }
        if (state == Tri.UNKNOWN) macros.put(name, new Macro(null, true, functionLike));
        else macros.put(name, new Macro(body, false, functionLike));
    }

    private void undef(String name) {
        if (name.isEmpty()) return;
        Tri state = current();
        if (state == Tri.TRUE) macros.remove(name);
        else if (state == Tri.UNKNOWN && macros.containsKey(name)) macros.put(name, new Macro(null, true, false));
    }

    private Tri definedTri(String name) {
        Macro macro = macros.get(name);
        if (macro == null) return Tri.FALSE;
        return macro.maybeDefined() ? Tri.UNKNOWN : Tri.TRUE;
    }

    // ------------------------------------------------------------------ expression evaluation

    /** A value that is either known or not. */
    private record Val(boolean known, long value) {
        static final Val UNKNOWN = new Val(false, 0);
        static Val of(long value) { return new Val(true, value); }
        static Val bool(boolean value) { return of(value ? 1 : 0); }
    }

    Tri evaluate(String expression) {
        try {
            Parser parser = new Parser(stripComments(expression), 0, new HashSet<>());
            Val value = parser.parseTernary();
            if (!parser.atEnd()) return Tri.UNKNOWN;
            return !value.known() ? Tri.UNKNOWN : Tri.of(value.value() != 0);
        } catch (RuntimeException malformed) {
            return Tri.UNKNOWN;
        }
    }

    private final class Parser {
        private final String text;
        private final int depth;
        private final Set<String> expanding;
        private int pos;
        private int nesting;

        Parser(String text, int depth, Set<String> expanding) {
            this.text = text;
            this.depth = depth;
            this.expanding = expanding;
        }

        boolean atEnd() { skipSpace(); return pos >= text.length(); }

        private void skipSpace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
        }

        private boolean take(String token) {
            skipSpace();
            if (!text.startsWith(token, pos)) return false;
            pos += token.length();
            return true;
        }

        /** Takes a single-character operator only when it is not the start of a longer one ({@code &} vs {@code &&}). */
        private boolean takeExact(String token, String... notFollowedBy) {
            skipSpace();
            if (!text.startsWith(token, pos)) return false;
            for (String longer : notFollowedBy) if (text.startsWith(longer, pos)) return false;
            pos += token.length();
            return true;
        }

        private void enter() {
            if (++nesting > MAX_NESTING) throw new IllegalStateException("expression nested too deeply");
        }

        Val parseTernary() {
            enter();
            try {
                Val condition = parseOr();
                if (!takeExact("?")) return condition;
                Val yes = parseTernary();
                if (!take(":")) throw new IllegalStateException("missing :");
                Val no = parseTernary();
                if (!condition.known()) return Val.UNKNOWN;
                return condition.value() != 0 ? yes : no;
            } finally {
                nesting--;
            }
        }

        private Val parseOr() {
            Val left = parseAnd();
            while (take("||")) {
                Val right = parseAnd();
                if ((left.known() && left.value() != 0) || (right.known() && right.value() != 0)) left = Val.bool(true);
                else if (left.known() && right.known()) left = Val.bool(false);
                else left = Val.UNKNOWN;
            }
            return left;
        }

        private Val parseAnd() {
            Val left = parseBitOr();
            while (take("&&")) {
                Val right = parseBitOr();
                if ((left.known() && left.value() == 0) || (right.known() && right.value() == 0)) left = Val.bool(false);
                else if (left.known() && right.known()) left = Val.bool(true);
                else left = Val.UNKNOWN;
            }
            return left;
        }

        private Val parseBitOr() {
            Val left = parseBitXor();
            while (takeExact("|", "||")) left = arith(left, parseBitXor(), '|');
            return left;
        }

        private Val parseBitXor() {
            Val left = parseBitAnd();
            while (takeExact("^")) left = arith(left, parseBitAnd(), '^');
            return left;
        }

        private Val parseBitAnd() {
            Val left = parseEquality();
            while (takeExact("&", "&&")) left = arith(left, parseEquality(), '&');
            return left;
        }

        private Val parseEquality() {
            Val left = parseRelational();
            while (true) {
                if (take("==")) left = compare(left, parseRelational(), "==");
                else if (take("!=")) left = compare(left, parseRelational(), "!=");
                else return left;
            }
        }

        private Val parseRelational() {
            Val left = parseShift();
            while (true) {
                if (take("<=")) left = compare(left, parseShift(), "<=");
                else if (take(">=")) left = compare(left, parseShift(), ">=");
                else if (takeExact("<", "<<")) left = compare(left, parseShift(), "<");
                else if (takeExact(">", ">>")) left = compare(left, parseShift(), ">");
                else return left;
            }
        }

        private Val parseShift() {
            Val left = parseAdditive();
            while (true) {
                if (take("<<")) left = arith(left, parseAdditive(), 'l');
                else if (take(">>")) left = arith(left, parseAdditive(), 'r');
                else return left;
            }
        }

        private Val parseAdditive() {
            Val left = parseMultiplicative();
            while (true) {
                if (takeExact("+")) left = arith(left, parseMultiplicative(), '+');
                else if (takeExact("-")) left = arith(left, parseMultiplicative(), '-');
                else return left;
            }
        }

        private Val parseMultiplicative() {
            Val left = parseUnary();
            while (true) {
                if (takeExact("*")) left = arith(left, parseUnary(), '*');
                else if (takeExact("/")) left = arith(left, parseUnary(), '/');
                else if (takeExact("%")) left = arith(left, parseUnary(), '%');
                else return left;
            }
        }

        private Val parseUnary() {
            enter();
            try {
                if (takeExact("!", "!=")) {
                    Val v = parseUnary();
                    return v.known() ? Val.bool(v.value() == 0) : Val.UNKNOWN;
                }
                if (takeExact("~")) {
                    Val v = parseUnary();
                    return v.known() ? Val.of(~v.value()) : Val.UNKNOWN;
                }
                if (takeExact("-")) {
                    Val v = parseUnary();
                    return v.known() ? Val.of(-v.value()) : Val.UNKNOWN;
                }
                if (takeExact("+")) return parseUnary();
                return parsePrimary();
            } finally {
                nesting--;
            }
        }

        private Val parsePrimary() {
            skipSpace();
            if (pos >= text.length()) throw new IllegalStateException("unexpected end");
            char c = text.charAt(pos);
            if (c == '(') {
                pos++;
                Val inner = parseTernary();
                if (!take(")")) throw new IllegalStateException("missing )");
                return inner;
            }
            if (Character.isDigit(c) || (c == '.' && pos + 1 < text.length() && Character.isDigit(text.charAt(pos + 1)))) return number();
            if (isIdentifierStart(c)) return identifier();
            throw new IllegalStateException("unexpected " + c);
        }

        private Val number() {
            int start = pos;
            if (text.startsWith("0x", pos) || text.startsWith("0X", pos)) {
                pos += 2;
                int digits = pos;
                while (pos < text.length() && Character.digit(text.charAt(pos), 16) >= 0) pos++;
                if (pos == digits) throw new IllegalStateException("bad hex");
                long value = Long.parseLong(text.substring(digits, pos), 16);
                skipIntegerSuffix();
                return Val.of(value);
            }
            while (pos < text.length() && Character.isDigit(text.charAt(pos))) pos++;
            if (pos < text.length() && (text.charAt(pos) == '.' || text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                // A floating-point literal: not a valid #if operand in C, and GLSL packs rarely mean it; do not guess.
                while (pos < text.length() && (Character.isLetterOrDigit(text.charAt(pos)) || text.charAt(pos) == '.')) pos++;
                return Val.UNKNOWN;
            }
            String digits = text.substring(start, pos);
            long value = digits.length() > 1 && digits.charAt(0) == '0' ? Long.parseLong(digits, 8) : Long.parseLong(digits);
            skipIntegerSuffix();
            return Val.of(value);
        }

        private void skipIntegerSuffix() {
            while (pos < text.length() && "uUlL".indexOf(text.charAt(pos)) >= 0) pos++;
        }

        private Val identifier() {
            int start = pos;
            while (pos < text.length() && isIdentifierPart(text.charAt(pos))) pos++;
            String name = text.substring(start, pos);
            if (name.equals("defined")) {
                skipSpace();
                boolean parenthesised = pos < text.length() && text.charAt(pos) == '(';
                if (parenthesised) pos++;
                skipSpace();
                int nameStart = pos;
                while (pos < text.length() && isIdentifierPart(text.charAt(pos))) pos++;
                String target = text.substring(nameStart, pos);
                if (target.isEmpty()) throw new IllegalStateException("defined needs a name");
                if (parenthesised && !take(")")) throw new IllegalStateException("missing )");
                Tri defined = definedTri(target);
                return defined == Tri.UNKNOWN ? Val.UNKNOWN : Val.bool(defined == Tri.TRUE);
            }
            Macro macro = macros.get(name);
            if (macro == null) {
                if (name.equals("true")) return Val.of(1);
                if (name.equals("false")) return Val.of(0);
                return Val.of(0); // undefined identifier
            }
            if (macro.maybeDefined() || macro.body() == null || macro.functionLike()) return Val.UNKNOWN;
            if (macro.body().isBlank() || depth >= MAX_MACRO_DEPTH || !expanding.add(name)) return Val.UNKNOWN;
            try {
                Parser inner = new Parser(stripComments(macro.body()), depth + 1, expanding);
                Val value = inner.parseTernary();
                return inner.atEnd() ? value : Val.UNKNOWN;
            } catch (RuntimeException notAnExpression) {
                return Val.UNKNOWN;
            } finally {
                expanding.remove(name);
            }
        }
    }

    private static Val compare(Val a, Val b, String operator) {
        if (!a.known() || !b.known()) return Val.UNKNOWN;
        boolean result = switch (operator) {
            case "==" -> a.value() == b.value();
            case "!=" -> a.value() != b.value();
            case "<" -> a.value() < b.value();
            case ">" -> a.value() > b.value();
            case "<=" -> a.value() <= b.value();
            default -> a.value() >= b.value();
        };
        return Val.bool(result);
    }

    private static Val arith(Val a, Val b, char operator) {
        if (!a.known() || !b.known()) return Val.UNKNOWN;
        long x = a.value(), y = b.value();
        switch (operator) {
            case '+': return Val.of(x + y);
            case '-': return Val.of(x - y);
            case '*': return Val.of(x * y);
            case '/': return y == 0 ? Val.UNKNOWN : Val.of(x / y);
            case '%': return y == 0 ? Val.UNKNOWN : Val.of(x % y);
            case '&': return Val.of(x & y);
            case '|': return Val.of(x | y);
            case '^': return Val.of(x ^ y);
            case 'l': return y < 0 || y > 62 ? Val.UNKNOWN : Val.of(x << y);
            case 'r': return y < 0 || y > 62 ? Val.UNKNOWN : Val.of(x >> y);
            default: return Val.UNKNOWN;
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Removes {@code //} and {@code /* *}{@code /} comments from one logical line. */
    static String stripComments(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') break;
            if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
                int end = text.indexOf("*/", i + 2);
                if (end < 0) break;
                out.append(' ');
                i = end + 2;
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    private static String firstIdentifier(String text) {
        String trimmed = text.strip();
        int i = 0;
        while (i < trimmed.length() && isIdentifierPart(trimmed.charAt(i))) i++;
        return trimmed.substring(0, i);
    }

    private static boolean isIdentifierStart(char c) { return Character.isLetter(c) || c == '_'; }
    private static boolean isIdentifierPart(char c) { return Character.isLetterOrDigit(c) || c == '_'; }

    /**
     * Returns {@code source} with every line that is certainly inactive replaced by an empty line, so line numbers stay
     * the same. Directive lines and lines in undecided regions are kept. Backslash continuations of directives are joined.
     */
    static String stripInactive(String source, Map<String, String> predefined) {
        ShaderConditionals state = new ShaderConditionals(predefined);
        String[] lines = source.split("(?<=\n)", -1);
        StringBuilder out = new StringBuilder(source.length());
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String body = trimEol(line);
            if (isDirective(body)) {
                StringBuilder logical = new StringBuilder(body);
                int last = i;
                while (logical.length() > 0 && logical.charAt(logical.length() - 1) == '\\' && last + 1 < lines.length) {
                    logical.setLength(logical.length() - 1);
                    last++;
                    logical.append(trimEol(lines[last]));
                }
                Tri before = state.current();
                boolean conditional = isConditionalDirective(logical.toString());
                state.accept(logical.toString());
                // Conditional directives always stay, so the text remains balanced for the compiler. Other directives
                // (define, include, extension...) in a dead region go. A continued directive spans several physical lines;
                // they are kept or blanked together.
                boolean blank = before == Tri.FALSE && !conditional;
                for (int k = i; k <= last; k++) out.append(blank ? eolOnly(lines[k]) : lines[k]);
                i = last;
            } else {
                out.append(state.current() == Tri.FALSE ? eolOnly(line) : line);
            }
        }
        return out.toString();
    }

    private static boolean isConditionalDirective(String logicalLine) {
        String line = stripComments(logicalLine).strip();
        if (line.isEmpty() || line.charAt(0) != '#') return false;
        int i = 1;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        int start = i;
        while (i < line.length() && Character.isLetter(line.charAt(i))) i++;
        return switch (line.substring(start, i)) {
            case "if", "ifdef", "ifndef", "elif", "else", "endif" -> true;
            default -> false;
        };
    }

    static boolean isDirective(String body) {
        int i = 0;
        while (i < body.length() && (body.charAt(i) == ' ' || body.charAt(i) == '\t')) i++;
        return i < body.length() && body.charAt(i) == '#';
    }

    static String trimEol(String line) {
        String body = line.endsWith("\n") ? line.substring(0, line.length() - 1) : line;
        return body.endsWith("\r") ? body.substring(0, body.length() - 1) : body;
    }

    private static String eolOnly(String line) {
        return line.endsWith("\r\n") ? "\r\n" : line.endsWith("\n") ? "\n" : "";
    }

    /** The macros a pack sees before it defines anything itself: OptiFine's standard macros for Minecraft 1.20.1. */
    static Map<String, String> defaultMacros() {
        Map<String, String> macros = new HashMap<>();
        macros.put("MC_VERSION", "12001");
        macros.put("MC_GL_VERSION", "460");
        macros.put("MC_GLSL_VERSION", "460");
        macros.put("MC_OS_WINDOWS", "");
        macros.put("MC_GL_VENDOR_OTHER", "");
        macros.put("MC_GL_RENDERER_OTHER", "");
        macros.put("MC_RENDER_QUALITY", "1.0");
        macros.put("MC_SHADOW_QUALITY", "1.0");
        macros.put("MC_HAND_DEPTH", "0.125");
        return macros;
    }
}
