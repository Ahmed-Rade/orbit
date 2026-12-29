package com.ahmed.zenallinone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Recursive-descent expression parser (Orbit v2).
 * Grammar:
 *   expr    := term (('+' | '-') term)*
 *   term    := unary (('*' | '/' | implicit) unary)*
 *   unary   := ('-' | '+') unary | power
 *   power   := postfix ('^' unary)?        // right-assoc; -2^2 = -4, 2^-2 ok
 *   postfix := primary ('%' | '!' | '°')*
 *   primary := number | '(' expr ')' | '|' expr '|' | '√' arg
 *            | func arg | 'pi' | 'π' | 'e' | 'x'
 *   arg     := '(' expr ')' | unary
 * Functions: sin cos tan asin acos atan ln log(=log10) sqrt abs exp.
 * Implicit multiplication: 2x, 2pi, 3sin(x), )(, x(x+1), 2(3+1).
 * Scientific notation (1e3, 2.5e-4) wins over constant e only when the
 * exponent is well-formed, so "2e" still means 2*e.
 */
public final class Calc {

    public static final class CalcException extends Exception {
        CalcException(String msg) { super(msg); }
    }

    private final String s;
    private final double xVal;
    private final boolean hasX;
    private final boolean degrees;
    /** Raw mode: domain errors yield NaN (graph/sonify gaps), syntax still throws. */
    private final boolean raw;
    private int pos;
    private int absDepth;

    private Calc(String s, double xVal, boolean hasX, boolean degrees, boolean raw) {
        this.s = s;
        this.xVal = xVal;
        this.hasX = hasX;
        this.degrees = degrees;
        this.raw = raw;
    }

    /** Plain evaluation (radians). Friendly error if the expression uses x. */
    public static double evaluate(String expr) throws CalcException {
        return evaluate(expr, false);
    }

    /** Plain evaluation with angle mode. Friendly error if it uses x. */
    public static double evaluate(String expr, boolean degrees) throws CalcException {
        String cleaned = clean(expr);
        Calc p = new Calc(cleaned, 0, false, degrees, false);
        double v = p.parseAll();
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            throw new CalcException("Result is out of range");
        }
        return v;
    }

    /** Evaluation with variable x bound. Domain errors throw friendly messages. */
    public static double evaluate(String expr, double x, boolean degrees)
            throws CalcException {
        String cleaned = clean(expr);
        Calc p = new Calc(cleaned, x, true, degrees, false);
        double v = p.parseAll();
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            throw new CalcException("Result is out of range");
        }
        return v;
    }

    /**
     * Graph/sonify sampling: never throws. Syntax or domain problems and
     * non-finite results all come back as NaN so callers can leave a gap.
     */
    public static double evaluateRaw(String expr, double x, boolean degrees) {
        try {
            String cleaned = clean(expr);
            Calc p = new Calc(cleaned, x, true, degrees, true);
            double v = p.parseAll();
            return (Double.isNaN(v) || Double.isInfinite(v)) ? Double.NaN : v;
        } catch (CalcException e) {
            return Double.NaN;
        }
    }

    /** Syntax-only validation (domain problems are fine, e.g. sqrt(x-10)). */
    public static void checkSyntax(String expr) throws CalcException {
        String cleaned = clean(expr);
        Calc p = new Calc(cleaned, 0, true, false, true);
        p.parseAll();
    }

    private double parseAll() throws CalcException {
        double v = parseExpr();
        if (pos != s.length()) throw new CalcException("That expression doesn't look right");
        return v;
    }

    /** Normalise display glyphs; fast path returns the string untouched. */
    private static String clean(String expr) throws CalcException {
        if (expr == null) throw new CalcException("Nothing to calculate");
        boolean needs = false;
        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (c == ' ' || c == ',' || c == '×' || c == '÷' || c == '−'
                    || c == '–' || c == 'π' || c == '²' || c == '³' || c == '·'
                    || (c >= 'A' && c <= 'Z')) { needs = true; break; }
        }
        String out = expr;
        if (needs) {
            StringBuilder sb = new StringBuilder(expr.length() + 4);
            for (int i = 0; i < expr.length(); i++) {
                char c = expr.charAt(i);
                switch (c) {
                    case ' ': case ',': break;
                    case '×': case '·': sb.append('*'); break;
                    case '÷': sb.append('/'); break;
                    case '−': case '–': sb.append('-'); break;
                    case 'π': sb.append("pi"); break;
                    case '²': sb.append("^2"); break;
                    case '³': sb.append("^3"); break;
                    default: sb.append(Character.toLowerCase(c)); break;
                }
            }
            out = sb.toString();
        }
        if (out.isEmpty()) throw new CalcException("Nothing to calculate");
        // The parser recurses; unbounded nesting overflows the stack.
        if (out.length() > MAX_LENGTH) {
            throw new CalcException("That expression is too long");
        }
        return out;
    }

    private char peek() { return pos < s.length() ? s.charAt(pos) : '\0'; }

    private double parseExpr() throws CalcException {
        double v = parseTerm();
        while (peek() == '+' || peek() == '-') {
            char op = s.charAt(pos++);
            double rhs = parseTerm();
            v = (op == '+') ? v + rhs : v - rhs;
        }
        return v;
    }

    private double parseTerm() throws CalcException {
        double v = parseUnary();
        while (true) {
            char c = peek();
            if (c == '*' || c == '/') {
                pos++;
                double rhs = parseUnary();
                if (c == '*') {
                    v *= rhs;
                } else if (rhs == 0.0) {
                    if (!raw) throw new CalcException("Can't divide by zero");
                    v = Double.NaN;
                } else {
                    v /= rhs;
                }
            } else if (startsPrimary(c)) {
                v *= parseUnary(); // implicit multiplication
            } else {
                break;
            }
        }
        return v;
    }

    private boolean startsPrimary(char c) {
        // '|' only opens an abs for implicit multiplication at depth 0;
        // inside |...| it is the closing bar.
        return c == '(' || c == '.' || (c == '|' && absDepth == 0) || c == '√'
                || Character.isDigit(c) || (c >= 'a' && c <= 'z');
    }

    static final int MAX_DEPTH = 200;
    private int depth;

    /** Every recursive path passes through here, so depth is bounded once. */
    private double parseUnary() throws CalcException {
        if (++depth > MAX_DEPTH) {
            throw new CalcException("That expression is nested too deeply");
        }
        try {
            return parseSigned();
        } finally {
            depth--;
        }
    }

    private double parseSigned() throws CalcException {
        if (peek() == '-') { pos++; return -parseUnary(); }
        if (peek() == '+') { pos++; return parseUnary(); }
        return parsePower();
    }

    private double parsePower() throws CalcException {
        double base = parsePostfix();
        if (peek() == '^') {
            pos++;
            double exp = parseUnary(); // right-assoc, allows 2^-2 and 2^3^2
            double v = Math.pow(base, exp);
            if (Double.isNaN(v) && !raw) {
                throw new CalcException("That power isn't a real number");
            }
            return v;
        }
        return base;
    }

    private double parsePostfix() throws CalcException {
        double v = parsePrimary();
        while (true) {
            char c = peek();
            if (c == '%') { pos++; v /= 100.0; }
            else if (c == '!') { pos++; v = factorial(v); }
            else if (c == '°') {
                pos++;
                if (!degrees) v = Math.toRadians(v); // in DEG mode ° is a no-op
            } else break;
        }
        return v;
    }

    private static final String[] FUNCS = {
            "arcsin", "arccos", "arctan", "asin", "acos", "atan",
            "log10", "sqrt", "sin", "cos", "tan", "abs", "exp", "ln", "log"
    };

    private double parsePrimary() throws CalcException {
        char c = peek();
        if (c == '(') {
            pos++;
            double v = parseExpr();
            if (peek() != ')') throw new CalcException("Missing a closing bracket");
            pos++;
            return v;
        }
        if (c == '|') {
            pos++;
            absDepth++;
            double v = parseExpr();
            absDepth--;
            if (peek() != '|') throw new CalcException("Missing a closing |");
            pos++;
            return Math.abs(v);
        }
        if (c == '√') {
            pos++;
            return applyFunc("sqrt", parseArg());
        }
        if (Character.isDigit(c) || c == '.') return parseNumber();
        if (c >= 'a' && c <= 'z') {
            for (String f : FUNCS) {
                if (s.startsWith(f, pos)) {
                    pos += f.length();
                    return applyFunc(f, parseArg());
                }
            }
            if (s.startsWith("pi", pos)) { pos += 2; return Math.PI; }
            if (c == 'e') { pos++; return Math.E; }
            if (c == 'x') {
                pos++;
                if (!hasX) {
                    throw new CalcException("That uses x — try Solve or Graph mode");
                }
                return xVal;
            }
            throw new CalcException("I don't recognise that — check the expression");
        }
        throw new CalcException("That expression doesn't look right");
    }

    /** Function argument: "(expr)" or a bare unary, e.g. sin(x), sin 30, √9. */
    private double parseArg() throws CalcException {
        if (peek() == '(') {
            pos++;
            double v = parseExpr();
            if (peek() != ')') throw new CalcException("Missing a closing bracket");
            pos++;
            return v;
        }
        return parseUnary();
    }

    static final int MAX_LENGTH = 2000;

    /** sin(180°) is 0, not 1.2e-16 (radian rounding noise). */
    private static double snap(double v) {
        return Math.abs(v) < 1e-15 ? 0 : v;
    }

    private double parseNumber() throws CalcException {
        int start = pos;
        boolean dot = false;
        while (pos < s.length()) {
            char ch = s.charAt(pos);
            if (Character.isDigit(ch)) pos++;
            else if (ch == '.' && !dot) { dot = true; pos++; }
            // "1..2" used to evaluate silently as 1 × .2
            else if (ch == '.') throw new CalcException("That number doesn't look right");
            else break;
        }
        // Scientific notation only if exponent is well-formed (1e3, 2.5e-4);
        // otherwise leave 'e' for the constant (2e = 2*e).
        if (peek() == 'e') {
            int j = pos + 1;
            if (j < s.length() && (s.charAt(j) == '+' || s.charAt(j) == '-')) j++;
            if (j < s.length() && Character.isDigit(s.charAt(j))) {
                pos = j;
                while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            }
        }
        String num = s.substring(start, pos);
        if (num.equals(".")) throw new CalcException("That number doesn't look right");
        try {
            return Double.parseDouble(num);
        } catch (NumberFormatException e) {
            throw new CalcException("That number doesn't look right");
        }
    }

    private double domain(String msg) throws CalcException {
        if (!raw) throw new CalcException(msg);
        return Double.NaN;
    }

    private double applyFunc(String f, double v) throws CalcException {
        switch (f) {
            case "sin": return degrees ? snap(Math.sin(Math.toRadians(v))) : Math.sin(v);
            case "cos": return degrees ? snap(Math.cos(Math.toRadians(v))) : Math.cos(v);
            case "tan": {
                double rad = degrees ? Math.toRadians(v) : v;
                if (Math.abs(Math.cos(rad)) < 1e-12) {
                    return domain("tan is undefined there (asymptote)");
                }
                return Math.tan(rad);
            }
            case "asin": case "arcsin":
                if (v < -1 || v > 1) return domain("asin needs a value between −1 and 1");
                return degrees ? Math.toDegrees(Math.asin(v)) : Math.asin(v);
            case "acos": case "arccos":
                if (v < -1 || v > 1) return domain("acos needs a value between −1 and 1");
                return degrees ? Math.toDegrees(Math.acos(v)) : Math.acos(v);
            case "atan": case "arctan":
                return degrees ? Math.toDegrees(Math.atan(v)) : Math.atan(v);
            case "ln":
                if (v <= 0) return domain("ln needs a positive number");
                return Math.log(v);
            case "log": case "log10":
                if (v <= 0) return domain("log needs a positive number");
                return Math.log10(v);
            case "sqrt":
                if (v < 0) return domain("Can't take the square root of a negative");
                return Math.sqrt(v);
            case "abs": return Math.abs(v);
            case "exp": return Math.exp(v);
            default: throw new CalcException("I don't recognise that function");
        }
    }

    private double factorial(double v) throws CalcException {
        if (Double.isNaN(v)) return Double.NaN;
        if (v == Math.floor(v)) {
            if (v < 0) return domain("Factorial isn't defined for negative integers");
            if (v > 170) return domain("That factorial is too big");
            double r = 1;
            for (int i = 2; i <= (int) v; i++) r *= i;
            return r;
        }
        // Non-integer: gamma(v+1) via Lanczos; poles at negative integers only.
        double g = gamma(v + 1);
        if (Double.isNaN(g) || Double.isInfinite(g)) {
            return domain("That factorial isn't defined there");
        }
        return g;
    }

    /** Lanczos approximation of the gamma function. */
    private static double gamma(double z) {
        final double[] p = {
                0.99999999999980993, 676.5203681218851, -1259.1392167224028,
                771.32342877765313, -176.61502916214059, 12.507343278686905,
                -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7
        };
        if (z < 0.5) {
            return Math.PI / (Math.sin(Math.PI * z) * gamma(1 - z));
        }
        z -= 1;
        double x = p[0];
        for (int i = 1; i < p.length; i++) x += p[i] / (z + i);
        double t = z + p.length - 1.5;
        return Math.sqrt(2 * Math.PI) * Math.pow(t, z + 0.5) * Math.exp(-t) * x;
    }

    /**
     * Clean display formatting: no trailing .0, max 10 decimal places,
     * thousands separators; scientific notation for very large/small values
     * (kept parseable, so a result can be reused as the next expression).
     */
    public static String format(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "Undefined";
        if (v == 0.0) return "0";
        double av = Math.abs(v);
        if (av >= 1e15 || av < 1e-9) {
            String s = String.format(Locale.US, "%.10e", v);
            int e = s.indexOf('e');
            String mant = s.substring(0, e);
            if (mant.contains(".")) {
                mant = mant.replaceAll("0+$", "").replaceAll("\\.$", "");
            }
            int exp = Integer.parseInt(s.substring(e + 1));
            return mant + "e" + exp;
        }
        BigDecimal bd = BigDecimal.valueOf(v).setScale(10, RoundingMode.HALF_UP)
                .stripTrailingZeros();
        String plain = bd.toPlainString();
        boolean neg = plain.startsWith("-");
        if (neg) plain = plain.substring(1);
        String intPart = plain, fracPart = "";
        int dot = plain.indexOf('.');
        if (dot >= 0) { intPart = plain.substring(0, dot); fracPart = plain.substring(dot); }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < intPart.length(); i++) {
            if (i > 0 && (intPart.length() - i) % 3 == 0) sb.append(',');
            sb.append(intPart.charAt(i));
        }
        return (neg ? "-" : "") + sb.toString() + fracPart;
    }
}
