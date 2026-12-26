package asura.client.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Разбор выражений: + - * / ^, скобки, проценты, "к" (тысяча) и "кк" (миллион). */
public class MathExpr {
    private final String s;
    private int pos, operators, depth;

    private MathExpr(String s) {
        this.s = s;
    }

    /** null, если это не пример: обычный текст, одно число, ошибка или деление на ноль. */
    public static String solve(String text) {
        String clean = text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "").replace(',', '.')
                .replace('х', '*').replace('x', '*').replace('×', '*').replace(':', '/').replace('k', 'к');
        if (clean.endsWith("=")) clean = clean.substring(0, clean.length() - 1);
        if (clean.isEmpty() || clean.length() > 100) return null;
        MathExpr e = new MathExpr(clean);
        try {
            double value = e.sum();
            if (e.pos != clean.length() || e.operators == 0 || !Double.isFinite(value)) return null;
            return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private boolean eat(char c) {
        if (pos < s.length() && s.charAt(pos) == c) {
            pos++;
            return true;
        }
        return false;
    }

    private double sum() {
        double v = product();
        while (true) {
            if (eat('+')) v += product();
            else if (eat('-')) v -= product();
            else return v;
            operators++;
        }
    }

    private double product() {
        double v = unary();
        while (true) {
            if (eat('*')) v *= unary();
            else if (eat('/')) v /= unary();
            else return v;
            operators++;
        }
    }

    private double unary() {
        if (++depth > 50) throw new IllegalStateException();
        double v = eat('-') ? -unary() : eat('+') ? unary() : power();
        depth--;
        return v;
    }

    private double power() {
        double v = value();
        if (eat('^')) {
            operators++;
            v = Math.pow(v, unary());
        }
        return v;
    }

    private double value() {
        double v;
        if (eat('(')) {
            v = sum();
            if (!eat(')')) throw new IllegalStateException();
        } else {
            int start = pos;
            while (pos < s.length() && (s.charAt(pos) >= '0' && s.charAt(pos) <= '9' || s.charAt(pos) == '.')) pos++;
            v = Double.parseDouble(s.substring(start, pos));
        }
        while (eat('к')) v *= 1000;
        if (eat('%')) {
            v /= 100;
            operators++;
        }
        return v;
    }
}
