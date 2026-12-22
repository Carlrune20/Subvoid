package subvoid.sim.shell;

import java.util.function.Function;

/** Whole number arithmetic for {@code $(( ))}. */
final class Sums {
    private static final String[][] LEVELS = {{"||"}, {"&&"}, {"==", "!="}, {"<=", ">=", "<", ">"}, {"+", "-"}, {"*", "/", "%"}};
    private static final int MAX_DEPTH = 50;

    private final String text;
    private final Function<String, String> variables;
    private int at, depth;

    private Sums(String text, Function<String, String> variables) {
        this.text = text;
        this.variables = variables;
    }

    static long value(String text, Function<String, String> variables) throws ShellError {
        Sums sums = new Sums(text, variables);
        long value = sums.level(0);
        sums.spaces();
        if (sums.at < text.length()) throw new ShellError("bad sum: " + text.strip());
        return value;
    }

    private void spaces() { while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++; }

    private String operator(int level) {
        spaces();
        for (String symbol : LEVELS[level]) if (text.startsWith(symbol, at)) return symbol;
        return null;
    }

    private long level(int level) throws ShellError {
        if (level == LEVELS.length) return single();
        long left = level(level + 1);
        for (String symbol = operator(level); symbol != null; symbol = operator(level)) {
            at += symbol.length();
            long right = level(level + 1);
            if ((symbol.equals("/") || symbol.equals("%")) && right == 0) throw new ShellError("division by zero");
            left = switch (symbol) {
                case "||" -> bit(left != 0 || right != 0);
                case "&&" -> bit(left != 0 && right != 0);
                case "==" -> bit(left == right);
                case "!=" -> bit(left != right);
                case "<=" -> bit(left <= right);
                case ">=" -> bit(left >= right);
                case "<" -> bit(left < right);
                case ">" -> bit(left > right);
                case "+" -> left + right;
                case "-" -> left - right;
                case "*" -> left * right;
                case "/" -> left / right;
                default -> left % right;
            };
        }
        return left;
    }

    private static long bit(boolean value) { return value ? 1 : 0; }

    private long single() throws ShellError {
        if (++depth > MAX_DEPTH) throw new ShellError("too deeply nested");
        try {
            spaces();
            if (at == text.length()) throw new ShellError("bad sum: " + text.strip());
            char c = text.charAt(at);
            if (c == '-' || c == '!') {
                at++;
                long value = single();
                return c == '-' ? -value : bit(value == 0);
            }
            if (c == '(') {
                at++;
                long value = level(0);
                spaces();
                if (at == text.length() || text.charAt(at++) != ')') throw new ShellError("missing )");
                return value;
            }
            int start = at;
            while (at < text.length() && (Character.isLetterOrDigit(text.charAt(at)) || text.charAt(at) == '_')) at++;
            String word = text.substring(start, at);
            if (word.isEmpty()) throw new ShellError("bad sum: " + text.strip());
            return number(Character.isDigit(c) ? word : variables.apply(word));
        } finally {
            depth--;
        }
    }

    /** Text that is not a number counts as 0, as in other shells. */
    static long number(String text) {
        try {
            return Long.parseLong(text.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
