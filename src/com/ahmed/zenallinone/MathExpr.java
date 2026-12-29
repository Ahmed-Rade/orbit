package com.ahmed.zenallinone;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java structured math expression editor model (Orbit v3).
 * No Android imports: fully JVM-testable.
 *
 * <p>Design: a tree of sequences. The root is a {@link Seq}; scope nodes
 * (power exponent, sqrt radicand, function argument, parentheses, fraction
 * numerator/denominator) own child sequences. Digits and '.' are single-char
 * TEXT nodes (so cursor movement and tap-to-place land between digits);
 * operators + − ×, '=', '!', '%' are single-char TEXT nodes; constants π/e
 * and variable x are single-char TEXT nodes. A POWER node sits after its
 * base in the parent sequence and owns the exponent sequence, which is what
 * lets the view render it raised/smaller. A FRAC node owns numerator and
 * denominator sequences.
 *
 * <p>Cursor: a (Seq, index) pair. Flattening the tree in document order
 * yields every legal cursor stop, including stops inside scopes; left/right
 * arrows simply walk that list, so navigation naturally enters exponents,
 * radicands, function arguments and fraction parts. The view records a hit
 * box per stop and maps taps back to a stop index.
 *
 * <p>Serialisation targets {@link Calc}: {@code x^(2)}, {@code sqrt(...)},
 * {@code sin(...)}, {@code ((num)/(den))}, π→pi, ×→*, −→-. Unbalanced
 * scopes auto-close by construction (the tree is always balanced); an empty
 * scope serialises a 0 placeholder so live preview keeps working while the
 * user is mid-typing (e.g. {@code sin(} previews as sin(0)).
 */
public final class MathExpr {

    public enum Kind { TEXT, POWER, SQRT, FUNC, PAREN, FRAC }

    /** A sequence of nodes; child sequences know their parent node. */
    public static final class Seq {
        public final int id;
        public final List<Node> nodes = new ArrayList<>();
        public Node parent;        // null for the root
        public int childIndex;     // which child slot of parent (frac: 0 num, 1 den)

        Seq(int id) { this.id = id; }
        public boolean isEmpty() { return nodes.isEmpty(); }
        public int size() { return nodes.size(); }
    }

    public static final class Node {
        public final int id;
        public final Kind kind;
        /** TEXT: the glyph. FUNC: function name (sin, ln, abs, ...). Else "". */
        public final String text;
        /** Scope children: POWER/SQRT/FUNC/PAREN have 1, FRAC has 2, TEXT 0. */
        public final List<Seq> children = new ArrayList<>();

        Node(int id, Kind kind, String text) {
            this.id = id;
            this.kind = kind;
            this.text = text;
        }
        public boolean isScope() { return kind != Kind.TEXT; }
    }

    /** One legal cursor position in document order. */
    public static final class Stop {
        public final Seq seq;
        public final int index;
        /** Node id immediately after / before the cursor, or -1. */
        public final int nodeAfterId;
        public final int nodeBeforeId;

        Stop(Seq seq, int index) {
            this.seq = seq;
            this.index = index;
            this.nodeAfterId = index < seq.nodes.size()
                    ? seq.nodes.get(index).id : -1;
            this.nodeBeforeId = index > 0 ? seq.nodes.get(index - 1).id : -1;
        }
    }

    /** Flattened token view for hit-testing / inspection. */
    public static final class Token {
        public final int id;
        public final Kind kind;
        public final String text;
        public final int depth;

        Token(Node n, int depth) {
            this.id = n.id;
            this.kind = n.kind;
            this.text = n.text;
            this.depth = depth;
        }
    }

    private int nextId = 1;
    private final Seq root;
    private Seq cursorSeq;
    private int cursorIndex;

    public MathExpr() {
        root = new Seq(nextId++);
        cursorSeq = root;
        cursorIndex = 0;
    }

    public Seq root() { return root; }
    public Seq cursorSeq() { return cursorSeq; }
    public int cursorIndexInSeq() { return cursorIndex; }
    public boolean isEmpty() { return root.nodes.isEmpty(); }

    private Node newNode(Kind kind, String text, int childCount) {
        Node n = new Node(nextId++, kind, text);
        for (int i = 0; i < childCount; i++) {
            Seq s = new Seq(nextId++);
            s.parent = n;
            s.childIndex = i;
            n.children.add(s);
        }
        return n;
    }

    private Node textNode(String glyph) { return newNode(Kind.TEXT, glyph, 0); }

    // ---- cursor stops / navigation ----

    public List<Stop> cursorStops() {
        List<Stop> out = new ArrayList<>();
        collectStops(root, out);
        return out;
    }

    private void collectStops(Seq seq, List<Stop> out) {
        for (int i = 0; i < seq.nodes.size(); i++) {
            out.add(new Stop(seq, i));
            Node n = seq.nodes.get(i);
            for (Seq child : n.children) collectStops(child, out);
        }
        out.add(new Stop(seq, seq.nodes.size()));
    }

    /** Index of the current cursor within {@link #cursorStops()}. */
    public int cursorStopIndex() {
        List<Stop> stops = cursorStops();
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).seq == cursorSeq && stops.get(i).index == cursorIndex) {
                return i;
            }
        }
        return stops.size() - 1;
    }

    public void setCursorStop(int stopIndex) {
        List<Stop> stops = cursorStops();
        int i = Math.max(0, Math.min(stopIndex, stops.size() - 1));
        cursorSeq = stops.get(i).seq;
        cursorIndex = stops.get(i).index;
    }

    public void setCursor(Seq seq, int index) {
        cursorSeq = seq;
        cursorIndex = Math.max(0, Math.min(index, seq.nodes.size()));
    }

    public void moveCursorToEnd() {
        cursorSeq = root;
        cursorIndex = root.nodes.size();
    }

    public void moveCursorToStart() {
        cursorSeq = root;
        cursorIndex = 0;
    }

    /** Move one stop left (into/out of scopes). Returns false at the start. */
    public boolean moveLeft() {
        int i = cursorStopIndex();
        if (i <= 0) return false;
        setCursorStop(i - 1);
        return true;
    }

    /** Move one stop right (into/out of scopes). Returns false at the end. */
    public boolean moveRight() {
        int i = cursorStopIndex();
        if (i >= cursorStops().size() - 1) return false;
        setCursorStop(i + 1);
        return true;
    }

    /** Node immediately after the cursor in its sequence, or null. */
    public Node nodeAfterCursor() {
        return cursorIndex < cursorSeq.nodes.size()
                ? cursorSeq.nodes.get(cursorIndex) : null;
    }

    public List<Token> tokens() {
        List<Token> out = new ArrayList<>();
        collectTokens(root, 0, out);
        return out;
    }

    private void collectTokens(Seq seq, int depth, List<Token> out) {
        for (Node n : seq.nodes) {
            out.add(new Token(n, depth));
            for (Seq child : n.children) collectTokens(child, depth + 1, out);
        }
    }

    // ---- insertion ----

    private void insertNodeAtCursor(Node n) {
        cursorSeq.nodes.add(cursorIndex, n);
        cursorIndex++;
    }

    /** Insert a single glyph (digit, '.', operator, π, e, x, !, %, =). */
    public void insertChar(char c) {
        String glyph;
        switch (c) {
            case '*': glyph = "×"; break;
            case '-': glyph = "−"; break;
            case '/': insertFraction(); return;
            case '^': insertPower(); return;
            case '(': insertParen(); return;
            case ')': closeScope(); return;
            default: glyph = String.valueOf(c); break;
        }
        if ((c == '!' || c == '%') && !hasPrimaryBeforeCursor()) {
            insertNodeAtCursor(textNode("0"));
        }
        insertNodeAtCursor(textNode(glyph));
    }

    /** Insert each char of a plain fragment (digits, "10", "×", ...). */
    public void insertText(String s) {
        if (s == null) return;
        for (int i = 0; i < s.length(); i++) insertChar(s.charAt(i));
    }

    private boolean isPrimaryNode(Node n) {
        if (n.kind != Kind.TEXT) return true;
        String t = n.text;
        return t.length() == 1 && (Character.isDigit(t.charAt(0))
                || t.equals(".") || t.equals("π") || t.equals("e")
                || t.equals("x") || t.equals("!") || t.equals("%"));
    }

    private boolean hasPrimaryBeforeCursor() {
        return cursorIndex > 0 && isPrimaryNode(cursorSeq.nodes.get(cursorIndex - 1));
    }

    /** Insert a scope node and place the cursor inside its first child. */
    private Node insertScope(Kind kind, String text, int childCount) {
        Node n = newNode(kind, text, childCount);
        cursorSeq.nodes.add(cursorIndex, n);
        cursorSeq = n.children.get(0);
        cursorIndex = 0;
        return n;
    }

    public void insertParen() { insertScope(Kind.PAREN, "", 1); }

    public void insertSqrt() { insertScope(Kind.SQRT, "", 1); }

    /** sin, cos, tan, asin, acos, atan, ln, log, abs, exp. */
    public void insertFunction(String name) { insertScope(Kind.FUNC, name, 1); }

    /**
     * Power key: inserts an exponent scope after the preceding base and
     * puts the cursor inside it. With no base, a 0 base is inserted first
     * so the expression stays parseable.
     */
    public void insertPower() {
        if (!hasPrimaryBeforeCursor()) insertNodeAtCursor(textNode("0"));
        insertScope(Kind.POWER, "", 1);
    }

    /** x² key: exponent prefilled, cursor lands after the whole power. */
    public void insertPowerPreset(String exponentPlain) {
        if (!hasPrimaryBeforeCursor()) insertNodeAtCursor(textNode("0"));
        Node n = newNode(Kind.POWER, "", 1);
        Seq exp = n.children.get(0);
        MathExpr tmp = parse(exponentPlain);
        adoptInto(exp, tmp.root);
        Seq parentSeq = cursorSeq;
        int at = cursorIndex;
        parentSeq.nodes.add(at, n);
        cursorSeq = parentSeq;
        cursorIndex = at + 1;
    }

    /**
     * Division key: builds a stacked fraction. The trailing primary run
     * before the cursor (number, x, scope, power chain, implicit product
     * like 2x) becomes the numerator and the cursor lands in the
     * denominator. With nothing before the cursor, both parts start empty
     * and the cursor lands in the numerator.
     */
    public void insertFraction() {
        Seq seq = cursorSeq;
        int idx = cursorIndex;
        int start = trailingPrimaryStart(seq, idx);
        Node frac = newNode(Kind.FRAC, "", 2);
        Seq num = frac.children.get(0);
        Seq den = frac.children.get(1);
        List<Node> moved = new ArrayList<>(seq.nodes.subList(start, idx));
        seq.nodes.subList(start, idx).clear();
        if (moved.size() == 1 && moved.get(0).kind == Kind.PAREN) {
            moved = new ArrayList<>(moved.get(0).children.get(0).nodes);
        }
        num.nodes.addAll(moved);
        seq.nodes.add(start, frac);
        if (moved.isEmpty()) {
            cursorSeq = num;
            cursorIndex = 0;
        } else {
            cursorSeq = den;
            cursorIndex = 0;
        }
    }

    /**
     * Start index of the contiguous primary run ending at {@code end}
     * (digits, constants, x, scopes, power+base chains, postfix !/%),
     * stopping at binary operators and '='. Returns {@code end} if none.
     */
    static int trailingPrimaryStart(Seq seq, int end) {
        int i = end;
        while (i > 0) {
            Node n = seq.nodes.get(i - 1);
            if (n.kind == Kind.POWER) {
                i--; // include the power; loop continues to include its base
                if (i == 0) break;
                continue;
            }
            if (!isPrimaryNodeStatic(n)) break;
            i--;
            // A scope/constant right after an operator ends the run; the
            // loop's next check on the operator handles that. But a digit
            // run preceded by a scope is an implicit product: keep going.
        }
        return i;
    }

    private static boolean isPrimaryNodeStatic(Node n) {
        if (n.kind != Kind.TEXT) return true;
        String t = n.text;
        return t.length() == 1 && (Character.isDigit(t.charAt(0))
                || t.equals(".") || t.equals("π") || t.equals("e")
                || t.equals("x") || t.equals("!") || t.equals("%"));
    }

    /** ')' key: leave the innermost scope; at top level, no-op. */
    public void closeScope() {
        Seq seq = cursorSeq;
        if (seq.parent == null) return;
        Node owner = seq.parent;
        Seq parentSeq = findParentSeq(owner);
        if (parentSeq == null) return;
        cursorSeq = parentSeq;
        cursorIndex = parentSeq.nodes.indexOf(owner) + 1;
    }

    private Seq findParentSeq(Node target) {
        return findParentSeq(root, target);
    }

    private Seq findParentSeq(Seq seq, Node target) {
        for (Node n : seq.nodes) {
            if (n == target) return seq;
            for (Seq child : n.children) {
                Seq hit = findParentSeq(child, target);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /**
     * Backspace. Deletes the node before the cursor (a whole scope node
     * goes at once). At the very start of a scope: if the scope is empty,
     * the scope node itself is deleted; otherwise the cursor first steps
     * out to just before the scope node (for a denominator, to the end of
     * the numerator), so a second backspace deletes the scope.
     */
    public void backspace() {
        if (cursorIndex > 0) {
            cursorSeq.nodes.remove(cursorIndex - 1);
            cursorIndex--;
            return;
        }
        Seq seq = cursorSeq;
        if (seq.parent == null) return; // start of expression
        Node owner = seq.parent;
        if (owner.kind == Kind.FRAC && seq.childIndex == 1
                && !owner.children.get(0).nodes.isEmpty()) {
            cursorSeq = owner.children.get(0);
            cursorIndex = cursorSeq.nodes.size();
            return;
        }
        Seq parentSeq = findParentSeq(owner);
        if (parentSeq == null) return;
        int at = parentSeq.nodes.indexOf(owner);
        boolean scopeEmpty = true;
        for (Seq child : owner.children) {
            if (!child.nodes.isEmpty()) { scopeEmpty = false; break; }
        }
        if (scopeEmpty) {
            parentSeq.nodes.remove(at);
            cursorSeq = parentSeq;
            cursorIndex = at;
        } else {
            cursorSeq = parentSeq;
            cursorIndex = at; // step out, before the scope node
        }
    }

    public void clear() {
        root.nodes.clear();
        cursorSeq = root;
        cursorIndex = 0;
    }

    /** Replace contents with a parsed plain string; cursor at end. */
    public void setFromPlain(String plain) {
        MathExpr parsed = parse(plain);
        root.nodes.clear();
        adoptInto(root, parsed.root);
        moveCursorToEnd();
    }

    /** Move nodes from {@code from} into {@code into}, re-parenting scopes. */
    private void adoptInto(Seq into, Seq from) {
        for (Node n : from.nodes) {
            into.nodes.add(n);
            reparent(n);
        }
        from.nodes.clear();
    }

    private void reparent(Node n) {
        for (int i = 0; i < n.children.size(); i++) {
            Seq child = n.children.get(i);
            child.parent = n;
            child.childIndex = i;
            for (Node c : child.nodes) reparent(c);
        }
    }

    // ---- serialisation ----

    /** Parser string for {@link Calc} (ASCII). Empty expression → "". */
    public String serialize() {
        return serializeSeq(root);
    }

    private String serializeSeq(Seq seq) {
        StringBuilder sb = new StringBuilder();
        for (Node n : seq.nodes) sb.append(serializeNode(n));
        return sb.toString();
    }

    private String serializeChild(Seq seq) {
        String s = serializeSeq(seq);
        return s.isEmpty() ? "0" : s;
    }

    private String serializeNode(Node n) {
        switch (n.kind) {
            case TEXT:
                if (n.text.equals("π")) return "pi";
                if (n.text.equals("×")) return "*";
                if (n.text.equals("−")) return "-";
                if (n.text.equals("÷")) return "/";
                return n.text;
            case POWER:
                return "^(" + serializeChild(n.children.get(0)) + ")";
            case SQRT:
                return "sqrt(" + serializeChild(n.children.get(0)) + ")";
            case FUNC:
                return n.text + "(" + serializeChild(n.children.get(0)) + ")";
            case PAREN:
                return "(" + serializeChild(n.children.get(0)) + ")";
            case FRAC:
                return "((" + serializeChild(n.children.get(0)) + ")/("
                        + serializeChild(n.children.get(1)) + "))";
            default:
                return "";
        }
    }

    /** Plain-text fallback rendering with display glyphs. */
    public String plainText() {
        return plainSeq(root);
    }

    private String plainSeq(Seq seq) {
        StringBuilder sb = new StringBuilder();
        for (Node n : seq.nodes) sb.append(plainNode(n));
        return sb.toString();
    }

    private String plainNode(Node n) {
        switch (n.kind) {
            case TEXT:
                return n.text;
            case POWER: {
                String e = plainSeq(n.children.get(0));
                return isSimplePlain(e) ? "^" + e : "^(" + e + ")";
            }
            case SQRT:
                return "√(" + plainSeq(n.children.get(0)) + ")";
            case FUNC:
                return n.text + "(" + plainSeq(n.children.get(0)) + ")";
            case PAREN:
                return "(" + plainSeq(n.children.get(0)) + ")";
            case FRAC: {
                String num = plainSeq(n.children.get(0));
                String den = plainSeq(n.children.get(1));
                String a = isSimplePlain(num) ? num : "(" + num + ")";
                String b = isSimplePlain(den) ? den : "(" + den + ")";
                return a + "/" + b;
            }
            default:
                return "";
        }
    }

    private static boolean isSimplePlain(String s) {
        if (s.isEmpty() || s.length() > 6) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '+' || c == '−' || c == '-' || c == '×' || c == '*'
                    || c == '=' || c == '/') return false;
        }
        return true;
    }

    // ---- parsing plain strings ----

    private static final String[] FUNCS = {
            "arcsin", "arccos", "arctan", "asin", "acos", "atan",
            "log10", "sqrt", "sin", "cos", "tan", "abs", "exp", "ln", "log"
    };

    /**
     * Parse a plain string (display glyphs or ASCII, e.g. history entries,
     * solver→graph conversion, examples) into the structured model.
     * {@code a/b} becomes a stacked fraction, {@code x^2} / {@code x^(2+1)}
     * an exponent scope, {@code sqrt(...)} / {@code √( ...)} a radicand
     * scope, {@code sin(...)} a function scope. Unbalanced brackets
     * auto-close at end of input; unknown characters are skipped.
     * Cursor lands at the end.
     */
    public static MathExpr parse(String plain) {
        MathExpr expr = new MathExpr();
        if (plain == null || tooComplex(plain)) return expr;
        Parser p = new Parser(expr, plain);
        p.parseInto(expr.root, '\0');
        expr.moveCursorToEnd();
        return expr;
    }

    private static boolean tooComplex(String s) {
        if (s.length() > Calc.MAX_LENGTH) return true;
        int scopes = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(' || c == '^' || c == '/') scopes++;
        }
        return scopes > Calc.MAX_DEPTH;
    }

    private static final class Parser {
        private final MathExpr owner;
        private final String s;
        private int pos;

        Parser(MathExpr owner, String s) {
            this.owner = owner;
            this.s = s;
        }

        private char peek() { return pos < s.length() ? s.charAt(pos) : '\0'; }

        private void skipSpaces() {
            while (peek() == ' ' || peek() == ',') pos++;
        }

        /**
         * Parse a flat sequence until {@code stop} (')' or '|' or '\0').
         * The stop char is not consumed.
         */
        void parseInto(Seq seq, char stop) {
            while (true) {
                skipSpaces();
                char c = peek();
                if (c == '\0' || c == stop) return;
                if (c == ')') {
                    if (stop == '\0') { pos++; continue; } // stray closer
                    return;
                }
                if (c == '|' && stop == '|') return; // closing abs bar
                if (c == '/' || c == '÷') {
                    pos++;
                    makeFraction(seq);
                    continue;
                }
                if (c == '^') {
                    pos++;
                    Node power = owner.newNode(Kind.POWER, "", 1);
                    parseExponentInto(power.children.get(0));
                    seq.nodes.add(power);
                    continue;
                }
                if (c == '²' || c == '³') {
                    pos++;
                    Node power = owner.newNode(Kind.POWER, "", 1);
                    power.children.get(0).nodes.add(
                            owner.textNode(c == '²' ? "2" : "3"));
                    seq.nodes.add(power);
                    continue;
                }
                parsePrimaryInto(seq);
            }
        }

        /** Exponent after '^': parenthesised scope or one signed primary. */
        private void parseExponentInto(Seq exp) {
            skipSpaces();
            if (peek() == '(') {
                pos++;
                parseInto(exp, ')');
                if (peek() == ')') pos++;
                return;
            }
            if (peek() == '−' || peek() == '-') {
                pos++;
                exp.nodes.add(owner.textNode("−"));
            } else if (peek() == '+') {
                pos++;
            }
            parsePrimaryInto(exp);
            // Nested power in exponent: 2^3^2 keeps ^2 inside the exponent.
            if (peek() == '^') {
                pos++;
                Node power = owner.newNode(Kind.POWER, "", 1);
                parseExponentInto(power.children.get(0));
                exp.nodes.add(power);
            }
        }

        /**
         * '/' just consumed: trailing primary run of seq becomes the
         * numerator; the next primary (parenthesised group or signed
         * primary with optional power/postfix) becomes the denominator.
         */
        private void makeFraction(Seq seq) {
            int start = trailingPrimaryStart(seq, seq.nodes.size());
            Node frac = owner.newNode(Kind.FRAC, "", 2);
            Seq num = frac.children.get(0);
            Seq den = frac.children.get(1);
            List<Node> moved = new ArrayList<>(
                    seq.nodes.subList(start, seq.nodes.size()));
            seq.nodes.subList(start, seq.nodes.size()).clear();
            // ((num)/(den)) round-trip: drop the numerator's parens.
            if (moved.size() == 1 && moved.get(0).kind == Kind.PAREN) {
                moved = new ArrayList<>(moved.get(0).children.get(0).nodes);
            }
            num.nodes.addAll(moved);
            skipSpaces();
            if (peek() == '(') {
                pos++;
                parseInto(den, ')');
                if (peek() == ')') pos++;
            } else {
                if (peek() == '−' || peek() == '-') {
                    pos++;
                    den.nodes.add(owner.textNode("−"));
                }
                parsePrimaryInto(den);
                if (peek() == '^') {
                    pos++;
                    Node power = owner.newNode(Kind.POWER, "", 1);
                    parseExponentInto(power.children.get(0));
                    den.nodes.add(power);
                }
                while (peek() == '!' || peek() == '%') {
                    den.nodes.add(owner.textNode(String.valueOf(s.charAt(pos++))));
                }
            }
            seq.nodes.add(frac);
        }

        /** One primary (or operator glyph) appended to seq. */
        private void parsePrimaryInto(Seq seq) {
            skipSpaces();
            char c = peek();
            if (c == '\0') return;
            if (Character.isDigit(c) || c == '.') {
                // Whole number run, one TEXT node per char.
                boolean dot = false;
                while (pos < s.length()) {
                    char ch = s.charAt(pos);
                    if (Character.isDigit(ch)) {
                        seq.nodes.add(owner.textNode(String.valueOf(ch)));
                        pos++;
                    } else if (ch == '.' && !dot) {
                        dot = true;
                        seq.nodes.add(owner.textNode("."));
                        pos++;
                    } else break;
                }
                return;
            }
            switch (c) {
                case '+': pos++; seq.nodes.add(owner.textNode("+")); return;
                case '-': case '−': case '–':
                    pos++; seq.nodes.add(owner.textNode("−")); return;
                case '*': case '×': case '·':
                    pos++; seq.nodes.add(owner.textNode("×")); return;
                case '=': pos++; seq.nodes.add(owner.textNode("=")); return;
                case '!': case '%':
                    pos++; seq.nodes.add(owner.textNode(String.valueOf(c))); return;
                case 'π': pos++; seq.nodes.add(owner.textNode("π")); return;
                case '(': {
                    pos++;
                    Node paren = owner.newNode(Kind.PAREN, "", 1);
                    parseInto(paren.children.get(0), ')');
                    if (peek() == ')') pos++;
                    // Unwrap ((num)/(den)) back to a bare fraction so
                    // serialize→parse round-trips keep the same shape.
                    Seq inner = paren.children.get(0);
                    if (inner.nodes.size() == 1
                            && inner.nodes.get(0).kind == Kind.FRAC) {
                        seq.nodes.add(inner.nodes.get(0));
                    } else {
                        seq.nodes.add(paren);
                    }
                    return;
                }
                case '|': {
                    pos++;
                    Node abs = owner.newNode(Kind.FUNC, "abs", 1);
                    parseInto(abs.children.get(0), '|');
                    if (peek() == '|') pos++;
                    seq.nodes.add(abs);
                    return;
                }
                case '√': {
                    pos++;
                    Node sqrt = owner.newNode(Kind.SQRT, "", 1);
                    parseArgInto(sqrt.children.get(0));
                    seq.nodes.add(sqrt);
                    return;
                }
                default:
                    break;
            }
            if (Character.isLetter(c)) {
                String lower = s.substring(pos).toLowerCase(java.util.Locale.US);
                for (String f : FUNCS) {
                    if (lower.startsWith(f)) {
                        // Don't eat "sin" out of a longer unknown word.
                        int after = pos + f.length();
                        if (after < s.length()
                                && Character.isLetter(s.charAt(after))
                                && !f.equals("e")) {
                            // e.g. "sine" — still treat as sin? No: only
                            // accept if next char can start an argument.
                            char nc = s.charAt(after);
                            if (nc != '(' && nc != 'x' && nc != 'π') continue;
                        }
                        pos += f.length();
                        if (f.equals("sqrt")) {
                            Node sqrt = owner.newNode(Kind.SQRT, "", 1);
                            parseArgInto(sqrt.children.get(0));
                            seq.nodes.add(sqrt);
                        } else {
                            String name = f;
                            if (name.equals("arcsin")) name = "asin";
                            if (name.equals("arccos")) name = "acos";
                            if (name.equals("arctan")) name = "atan";
                            if (name.equals("log10")) name = "log";
                            Node fn = owner.newNode(Kind.FUNC, name, 1);
                            parseArgInto(fn.children.get(0));
                            seq.nodes.add(fn);
                        }
                        return;
                    }
                }
                if (lower.startsWith("pi")) {
                    pos += 2;
                    seq.nodes.add(owner.textNode("π"));
                    return;
                }
                pos++;
                // x, e, or any other letter kept as a glyph.
                seq.nodes.add(owner.textNode(String.valueOf(Character.toLowerCase(c))));
                return;
            }
            pos++; // unknown char: skip
        }

        /** Function/sqrt argument: parenthesised group or one primary. */
        private void parseArgInto(Seq arg) {
            skipSpaces();
            if (peek() == '(') {
                pos++;
                parseInto(arg, ')');
                if (peek() == ')') pos++;
            } else {
                parsePrimaryInto(arg);
            }
        }
    }
}
