package com.advancedjava.agentscope.lab.tool;

/**
 * 算术表达式递归下降解析器：支持 + - * /、括号、小数与一元正负号。
 *
 * <p>教学演示范围；遇到非法输入立即抛 IllegalArgumentException，
 * 由注册表转为错误结果回填给模型。
 */
class ExprParser {

    private final String expr;
    private int pos = 0;

    ExprParser(String expr) {
        this.expr = expr;
    }

    double parse() {
        double value = parseExpr();
        skipWhitespace();
        if (pos < expr.length()) {
            throw new IllegalArgumentException("无法解析的字符: " + expr.substring(pos));
        }
        return value;
    }

    private double parseExpr() {
        double value = parseTerm();
        while (true) {
            skipWhitespace();
            char c = peek();
            if (c == '+') {
                pos++;
                value += parseTerm();
            } else if (c == '-') {
                pos++;
                value -= parseTerm();
            } else {
                return value;
            }
        }
    }

    private double parseTerm() {
        double value = parseFactor();
        while (true) {
            skipWhitespace();
            char c = peek();
            if (c == '*') {
                pos++;
                value *= parseFactor();
            } else if (c == '/') {
                pos++;
                value /= parseFactor();
            } else {
                return value;
            }
        }
    }

    private double parseFactor() {
        skipWhitespace();
        char c = peek();
        if (c == '\0') {
            throw new IllegalArgumentException("表达式不完整");
        }
        if (c == '(') {
            pos++;
            double value = parseExpr();
            skipWhitespace();
            if (peek() != ')') {
                throw new IllegalArgumentException("缺少右括号");
            }
            pos++;
            return value;
        }
        if (c == '+' || c == '-') {
            pos++;
            double value = parseFactor();
            return c == '-' ? -value : value;
        }
        if (Character.isDigit(c) || c == '.') {
            return parseNumber();
        }
        throw new IllegalArgumentException("非法字符: " + c);
    }

    private double parseNumber() {
        int start = pos;
        while (pos < expr.length()
                && (Character.isDigit(expr.charAt(pos)) || expr.charAt(pos) == '.')) {
            pos++;
        }
        try {
            return Double.parseDouble(expr.substring(start, pos));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "非法数字: " + expr.substring(start, pos));
        }
    }

    private char peek() {
        return pos < expr.length() ? expr.charAt(pos) : '\0';
    }

    private void skipWhitespace() {
        while (pos < expr.length() && Character.isWhitespace(expr.charAt(pos))) {
            pos++;
        }
    }

    /** 整数结果去掉小数尾巴，如 14.0 → 14 */
    static String format(double value) {
        if (value == Math.floor(value) && !Double.isInfinite(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }
}
