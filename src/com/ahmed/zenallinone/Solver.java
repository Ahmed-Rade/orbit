package com.ahmed.zenallinone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Numeric equation solver for f(x) = lhs - rhs.
 * Scan + sign-change bisection, tangent-root detection via local minima
 * of |f|, and pole rejection (a sign change across a discontinuity such
 * as 1/(x-2) is not a root). Pure logic, no Android dependencies.
 *
 * Search range: [-100, 100] in radians; [-360, 360] in degrees so that
 * e.g. sin(x) = 0.5 in DEG mode finds both 30 and 150.
 */
public final class Solver {
    private Solver() {}

    /**
     * "Try a challenge" equations (Orbit v4), in radians. Every one is
     * covered by CalcV4Test: residual in the ORIGINAL equation plus
     * known root counts/values, including extraneous-root rejection
     * for the sqrt/abs cases. UI labels mirror this order.
     */
    public static final String[] CHALLENGES = {
            "x^3-2x-5=0",
            "x^4-5x^2+4=0",
            "sqrt(x+3)=x-1",
            "|x-2|=3",
            "2^x=x+4",
            "ln(x)+x=2",
            "sin(x)=x/2",
    };

    /**
     * Convert solver input to a graphable expression (Solve → Graph).
     * An equation {@code LHS = RHS} becomes {@code (LHS)-(RHS)} so the
     * plotted curve y = LHS − RHS crosses zero exactly at the roots;
     * a bare expression is graphed as-is. Both sides are syntax-checked
     * so the caller gets a friendly error instead of an empty graph.
     */
    public static String graphExpression(String equation) throws Calc.CalcException {
        if (equation == null || equation.trim().isEmpty()) {
            throw new Calc.CalcException("Type an equation first, like 2x + 3 = 7");
        }
        String eq = equation.trim();
        int firstEq = eq.indexOf('=');
        if (firstEq < 0) {
            Calc.checkSyntax(eq);
            return eq;
        }
        if (eq.indexOf('=', firstEq + 1) >= 0) {
            throw new Calc.CalcException("Only one = sign, please");
        }
        String lhs = eq.substring(0, firstEq).trim();
        String rhs = eq.substring(firstEq + 1).trim();
        if (lhs.isEmpty() || rhs.isEmpty()) {
            throw new Calc.CalcException("Both sides of = need something");
        }
        try {
            Calc.checkSyntax(lhs);
        } catch (Calc.CalcException e) {
            throw new Calc.CalcException("Left side: " + e.getMessage());
        }
        try {
            Calc.checkSyntax(rhs);
        } catch (Calc.CalcException e) {
            throw new Calc.CalcException("Right side: " + e.getMessage());
        }
        if (rhs.equals("0")) return lhs;
        return "(" + lhs + ")-(" + rhs + ")";
    }

    public static List<Double> solve(String equation, boolean degrees)
            throws Calc.CalcException {
        if (equation == null || equation.trim().isEmpty()) {
            throw new Calc.CalcException("Type an equation first, like 2x + 3 = 7");
        }
        String eq = equation.trim();
        int firstEq = eq.indexOf('=');
        String lhs, rhs;
        if (firstEq < 0) {
            lhs = eq;
            rhs = "0";
        } else {
            if (eq.indexOf('=', firstEq + 1) >= 0) {
                throw new Calc.CalcException("Only one = sign, please");
            }
            lhs = eq.substring(0, firstEq).trim();
            rhs = eq.substring(firstEq + 1).trim();
            if (lhs.isEmpty() || rhs.isEmpty()) {
                throw new Calc.CalcException("Both sides of = need something");
            }
        }
        // Syntax-check each side so typos get a friendly error, not "no roots".
        try {
            Calc.checkSyntax(lhs);
        } catch (Calc.CalcException e) {
            throw new Calc.CalcException("Left side: " + e.getMessage());
        }
        try {
            Calc.checkSyntax(rhs);
        } catch (Calc.CalcException e) {
            throw new Calc.CalcException("Right side: " + e.getMessage());
        }
        final String fExpr = "(" + lhs + ")-(" + rhs + ")";

        double lo = degrees ? -360 : -100;
        double hi = degrees ? 360 : 100;
        int n = degrees ? 16000 : 8000;
        double step = (hi - lo) / n;
        double[] xs = new double[n + 1];
        double[] fs = new double[n + 1];
        int finite = 0, nearZero = 0;
        for (int i = 0; i <= n; i++) {
            xs[i] = lo + i * step;
            fs[i] = Calc.evaluateRaw(fExpr, xs[i], degrees);
            if (isFinite(fs[i])) {
                finite++;
                if (Math.abs(fs[i]) < 1e-12) nearZero++;
            }
        }
        if (finite == 0) {
            throw new Calc.CalcException(
                    "That isn't defined anywhere in the search range");
        }
        if (nearZero > finite * 0.9) {
            throw new Calc.CalcException(
                    "Every x works — that's an identity, not an equation to solve");
        }

        List<Double> roots = new ArrayList<>();

        // Exact hits + sign changes.
        for (int i = 0; i <= n; i++) {
            if (isFinite(fs[i]) && fs[i] == 0.0) addRoot(roots, xs[i]);
            if (i == n) break;
            double fa = fs[i], fb = fs[i + 1];
            if (!isFinite(fa) || !isFinite(fb) || fa == 0.0 || fb == 0.0) continue;
            if ((fa < 0) != (fb < 0)) {
                Double r = bisect(fExpr, degrees, xs[i], xs[i + 1], fa, fb);
                if (r != null) addRoot(roots, r);
            }
        }

        // Tangent roots: local minima of |f| that dip sharply toward zero,
        // e.g. (x-2)^2 = 0, where there is no sign change.
        for (int i = 1; i < n; i++) {
            double a = Math.abs(fs[i - 1]), b = Math.abs(fs[i]), c = Math.abs(fs[i + 1]);
            if (!isFinite(a) || !isFinite(b) || !isFinite(c)) continue;
            if (b > a || b > c) continue;
            double neighbour = Math.max(a, c);
            // Must dip well below neighbours (rules out x^2+1's shallow min)
            // unless it is already essentially zero.
            if (b > 1e-9 && b > 0.5 * neighbour) continue;
            Double r = minimiseAbs(fExpr, degrees, xs[i - 1], xs[i + 1]);
            if (r != null) addRoot(roots, r);
        }

        if (roots.isEmpty()) {
            throw new Calc.CalcException("No solutions found for x between "
                    + Calc.format(lo) + " and " + Calc.format(hi)
                    + (degrees ? " (degrees)" : ""));
        }
        Collections.sort(roots);
        // Final dedupe pass after sorting.
        List<Double> deduped = new ArrayList<>();
        for (double r : roots) {
            double snapped = Math.abs(r) < 5e-13 ? 0 : r;
            if (deduped.isEmpty()
                    || Math.abs(snapped - deduped.get(deduped.size() - 1)) > 1e-6) {
                deduped.add(snapped);
            }
        }
        // Verify every candidate in the ORIGINAL equation (lhs vs rhs
        // evaluated separately, both must be defined there). This is
        // what rejects extraneous roots: e.g. squaring sqrt(x+3)=x-1
        // also yields (3-sqrt(17))/2, where lhs is ~1.56 and rhs ~-1.56,
        // and a candidate where ln/sqrt is undefined can never pass.
        List<Double> out = new ArrayList<>();
        for (double r : deduped) {
            if (verifyRoot(lhs, rhs, r, degrees)) out.add(r);
        }
        if (out.isEmpty()) {
            throw new Calc.CalcException("No solutions found for x between "
                    + Calc.format(lo) + " and " + Calc.format(hi)
                    + (degrees ? " (degrees)" : ""));
        }
        return out;
    }

    /**
     * True iff both sides of the original equation are defined at
     * {@code x} and agree there (absolute tolerance, plus a small
     * relative term for large-magnitude sides).
     */
    static boolean verifyRoot(String lhs, String rhs, double x,
                              boolean degrees) {
        double l = Calc.evaluateRaw(lhs, x, degrees);
        double r = Calc.evaluateRaw(rhs, x, degrees);
        if (!isFinite(l) || !isFinite(r)) return false;
        double tol = 1e-6 + 1e-9 * Math.max(Math.abs(l), Math.abs(r));
        return Math.abs(l - r) <= tol;
    }

    private static boolean isFinite(double v) {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }

    private static void addRoot(List<Double> roots, double r) {
        for (double existing : roots) {
            if (Math.abs(existing - r) <= 1e-6) return;
        }
        if (roots.size() < 200) roots.add(r);
    }

    /**
     * Bisection on a sign-change bracket. Returns null if the bracket
     * actually straddles a pole/discontinuity: there |f| grows as the
     * interval shrinks instead of shrinking toward zero.
     */
    private static Double bisect(String fExpr, boolean degrees,
                                 double a, double b, double fa, double fb) {
        double scale = Math.max(1.0, Math.min(Math.abs(fa), Math.abs(fb)));
        double bestX = Math.abs(fa) < Math.abs(fb) ? a : b;
        double bestF = Math.min(Math.abs(fa), Math.abs(fb));
        for (int iter = 0; iter < 100 && (b - a) > 1e-13; iter++) {
            double mid = 0.5 * (a + b);
            double fm = Calc.evaluateRaw(fExpr, mid, degrees);
            if (!isFinite(fm)) {
                // Undefined point inside bracket: nudge toward the a side.
                b = mid;
                continue;
            }
            if (Math.abs(fm) < bestF) { bestF = Math.abs(fm); bestX = mid; }
            if (fm == 0.0) return mid;
            if ((fm < 0) == (fa < 0)) { a = mid; fa = fm; }
            else { b = mid; fb = fm; }
        }
        // True root: best |f| tiny in absolute terms, or tiny relative to
        // the bracket's endpoint values (steep functions). Pole: |f| stays
        // huge. Jump discontinuity: |f| stays ~constant, not tiny.
        if (bestF <= 1e-7 || bestF <= 1e-4 * scale && bestF < Math.min(Math.abs(fa), Math.abs(fb))) {
            return bestX;
        }
        // Extra check: sample either side of the candidate. A real root has
        // small |f| nearby on both sides; a pole blows up.
        double d = 1e-7;
        double fl = Math.abs(Calc.evaluateRaw(fExpr, bestX - d, degrees));
        double fr = Math.abs(Calc.evaluateRaw(fExpr, bestX + d, degrees));
        if (isFinite(fl) && isFinite(fr) && fl <= 1e-4 * scale && fr <= 1e-4 * scale) {
            return bestX;
        }
        return null;
    }

    /** Golden-section minimisation of |f|; root only if the minimum is ~0. */
    private static Double minimiseAbs(String fExpr, boolean degrees,
                                      double a, double b) {
        final double gr = (Math.sqrt(5) - 1) / 2;
        double c = b - gr * (b - a);
        double d = a + gr * (b - a);
        double fc = absF(fExpr, degrees, c);
        double fd = absF(fExpr, degrees, d);
        for (int iter = 0; iter < 80 && (b - a) > 1e-12; iter++) {
            if (fc < fd) {
                b = d; d = c; fd = fc;
                c = b - gr * (b - a);
                fc = absF(fExpr, degrees, c);
            } else {
                a = c; c = d; fc = fd;
                d = a + gr * (b - a);
                fd = absF(fExpr, degrees, d);
            }
        }
        double mid = 0.5 * (a + b);
        double fm = absF(fExpr, degrees, mid);
        return (isFinite(fm) && fm <= 1e-7) ? mid : null;
    }

    private static double absF(String fExpr, boolean degrees, double x) {
        double v = Calc.evaluateRaw(fExpr, x, degrees);
        return isFinite(v) ? Math.abs(v) : Double.POSITIVE_INFINITY;
    }
}
