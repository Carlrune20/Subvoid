package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The parts of a script, and the parser that finds them. */
final class Script {
    /** Part of a word. Unquoted values are split at spaces, and unquoted text may hold * and ?. */
    sealed interface Part {
        boolean quoted();
    }

    record Text(String text, boolean quoted) implements Part {}

    record Variable(String name, boolean quoted) implements Part {}

    record Output(Node script, boolean quoted) implements Part {}

    record Sum(List<Part> expression, boolean quoted) implements Part {}

    record Word(List<Part> parts) {
        /** The word itself if nothing in it is quoted or replaced, and otherwise null. */
        String plain() { return parts.size() == 1 && parts.getFirst() instanceof Text t && !t.quoted ? t.text : null; }
    }

    /** @param kind one of {@code <}, {@code >} and {@code >>} */
    record Redirect(String kind, Word file) {}

    record Assign(String name, Word value) {}

    sealed interface Node {}

    record Command(List<Assign> assigns, List<Word> words, List<Redirect> redirects) implements Node {}

    record Pipe(List<Node> stages, boolean negate) implements Node {}

    /** @param when run the right side only after success (true) or failure (false) */
    record Chain(Node left, Node right, boolean when) implements Node {}

    record Sequence(List<Node> steps) implements Node {}

    record If(Node test, Node then, Node otherwise) implements Node {}

    record While(Node test, Node body, boolean until) implements Node {}

    record For(String name, List<Word> words, Node body) implements Node {}

    record Redirected(Node inner, List<Redirect> redirects) implements Node {}

    private static final int MAX_DEPTH = 40;
    private static final Set<String> CLOSERS = Set.of("then", "elif", "else", "fi", "do", "done", "}");

    private final String text;
    private final int depth;
    private int at;

    private Script(String text, int depth) throws ShellError {
        if (depth > MAX_DEPTH) throw new ShellError("too deeply nested");
        this.text = text;
        this.depth = depth;
    }

    static Node parse(String text) throws ShellError { return parse(text, 0); }

    private static Node parse(String text, int depth) throws ShellError {
        Script script = new Script(text.replace("\r", ""), depth);
        Node node = script.sequence(0);
        if (script.at < script.text.length()) throw new ShellError("syntax error near " + script.rest());
        return node;
    }

    private String rest() {
        String rest = text.substring(at).strip();
        return rest.isEmpty() ? "the end" : rest.lines().findFirst().orElse("").split(" ")[0];
    }

    private char peek() { return at < text.length() ? text.charAt(at) : 0; }

    private boolean take(String symbol) {
        spaces();
        if (!text.startsWith(symbol, at)) return false;
        at += symbol.length();
        return true;
    }

    /** Skips spaces, comments and escaped line breaks. */
    private void spaces() {
        while (true) {
            if (peek() == ' ' || peek() == '\t') at++;
            else if (text.startsWith("\\\n", at)) at += 2;
            else if (peek() == '#' && (at == 0 || " \t\n;".indexOf(text.charAt(at - 1)) >= 0)) while (peek() != 0 && peek() != '\n') at++;
            else return;
        }
    }

    /** The next word if it is plain text, without moving past it. */
    private String glance() {
        spaces();
        int end = at;
        while (end < text.length() && " \t\n;|&<>()\"'$\\`".indexOf(text.charAt(end)) < 0) end++;
        return end < text.length() && "\"'$\\`(".indexOf(text.charAt(end)) >= 0 ? "" : text.substring(at, end);
    }

    private void expect(String word, String after) throws ShellError {
        if (!glance().equals(word)) throw new ShellError("syntax error: expected " + word + " after " + after + ", not " + rest());
        at += word.length();
    }

    private Node sequence(int nested) throws ShellError {
        if (depth + nested > MAX_DEPTH) throw new ShellError("too deeply nested");
        List<Node> steps = new ArrayList<>();
        while (true) {
            spaces();
            if (peek() == '\n' || peek() == ';') {
                at++;
                continue;
            }
            if (peek() == 0 || CLOSERS.contains(glance())) return new Sequence(steps);
            steps.add(chain(nested));
            spaces();
            if (peek() != 0 && peek() != '\n' && peek() != ';' && !CLOSERS.contains(glance())) throw new ShellError("syntax error near " + rest());
        }
    }

    private Node chain(int nested) throws ShellError {
        Node left = pipe(nested);
        while (true) {
            boolean and = take("&&");
            if (!and && !take("||")) return left;
            while (peek() == ' ' || peek() == '\n') at++;
            left = new Chain(left, pipe(nested), and);
        }
    }

    private Node pipe(int nested) throws ShellError {
        boolean negate = glance().equals("!");
        if (negate) at++;
        List<Node> stages = new ArrayList<>(List.of(command(nested)));
        while (true) {
            spaces();
            if (peek() != '|' || text.startsWith("||", at)) return stages.size() == 1 && !negate ? stages.getFirst() : new Pipe(stages, negate);
            at++;
            while (peek() == ' ' || peek() == '\n') at++;
            stages.add(command(nested));
        }
    }

    private Node command(int nested) throws ShellError {
        Node block = switch (glance()) {
            case "if" -> {
                at += 2;
                yield ifBlock(nested);
            }
            case "while", "until" -> {
                boolean until = glance().equals("until");
                at += 5;
                Node test = sequence(nested + 1);
                yield new While(test, body(nested), until);
            }
            case "for" -> {
                at += 3;
                String name = glance();
                if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new ShellError("syntax error: for needs a name, not " + rest());
                at += name.length();
                expect("in", "for " + name);
                List<Word> words = new ArrayList<>();
                for (spaces(); peek() != 0 && peek() != ';' && peek() != '\n'; spaces()) words.add(word());
                while (peek() == ';' || peek() == '\n' || peek() == ' ') at++;
                yield new For(name, words, body(nested));
            }
            default -> null;
        };
        if (block != null) {
            List<Redirect> redirects = new ArrayList<>();
            while (redirect(redirects)) spaces();
            return redirects.isEmpty() ? block : new Redirected(block, redirects);
        }
        List<Assign> assigns = new ArrayList<>();
        List<Word> words = new ArrayList<>();
        List<Redirect> redirects = new ArrayList<>();
        for (spaces(); peek() != 0 && "\n;|&".indexOf(peek()) < 0; spaces()) {
            if (redirect(redirects)) continue;
            int equals = at;
            while (equals < text.length() && (Character.isLetterOrDigit(text.charAt(equals)) || text.charAt(equals) == '_')) equals++;
            if (words.isEmpty() && equals > at && !Character.isDigit(peek()) && equals < text.length() && text.charAt(equals) == '=') {
                String name = text.substring(at, equals);
                at = equals + 1;
                assigns.add(new Assign(name, peek() == 0 || " \t\n;|&".indexOf(peek()) >= 0 ? new Word(List.of()) : word()));
            } else words.add(word());
        }
        if (peek() == '&' && !text.startsWith("&&", at)) throw new ShellError("background jobs are not supported");
        if (assigns.isEmpty() && words.isEmpty() && redirects.isEmpty()) throw new ShellError("syntax error near " + rest());
        return new Command(assigns, words, redirects);
    }

    private Node ifBlock(int nested) throws ShellError {
        Node test = sequence(nested + 1);
        expect("then", "if");
        Node then = sequence(nested + 1), otherwise = null;
        if (glance().equals("elif")) {
            at += 4;
            return new If(test, then, ifBlock(nested + 1));
        }
        if (glance().equals("else")) {
            at += 4;
            otherwise = sequence(nested + 1);
        }
        expect("fi", "then");
        return new If(test, then, otherwise);
    }

    private Node body(int nested) throws ShellError {
        expect("do", "the condition");
        Node body = sequence(nested + 1);
        expect("done", "do");
        return body;
    }

    private boolean redirect(List<Redirect> redirects) throws ShellError {
        String kind = take(">>") ? ">>" : take(">") ? ">" : take("<") ? "<" : null;
        if (kind == null) return false;
        spaces();
        redirects.add(new Redirect(kind, word()));
        return true;
    }

    private Word word() throws ShellError {
        List<Part> parts = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        while (peek() != 0 && " \t\n;|&<>".indexOf(peek()) < 0) {
            char c = text.charAt(at);
            if (c == '\'') {
                int end = text.indexOf('\'', at + 1);
                if (end < 0) throw new ShellError("missing '");
                flush(parts, plain, false);
                parts.add(new Text(text.substring(at + 1, end), true));
                at = end + 1;
            } else if (c == '"') {
                flush(parts, plain, false);
                at++;
                parts.add(new Text("", true));
                while (peek() != '"') {
                    if (peek() == 0) throw new ShellError("missing \"");
                    if (peek() == '\\' && at + 1 < text.length() && "\"\\$".indexOf(text.charAt(at + 1)) >= 0) {
                        plain.append(text.charAt(at + 1));
                        at += 2;
                    } else if (peek() == '$') dollar(parts, plain, true);
                    else plain.append(text.charAt(at++));
                }
                flush(parts, plain, true);
                at++;
            } else if (c == '\\' && at + 1 < text.length()) {
                flush(parts, plain, false);
                parts.add(new Text(text.substring(at + 1, at + 2), true));
                at += 2;
            } else if (c == '$') dollar(parts, plain, false);
            else if (c == '(' || c == ')') throw new ShellError("syntax error near " + c);
            else {
                plain.append(c);
                at++;
            }
        }
        flush(parts, plain, false);
        if (parts.isEmpty()) throw new ShellError("syntax error near " + rest());
        return new Word(parts);
    }

    private static void flush(List<Part> parts, StringBuilder plain, boolean quoted) {
        if (plain.length() > 0) parts.add(new Text(plain.toString(), quoted));
        plain.setLength(0);
    }

    private void dollar(List<Part> parts, StringBuilder plain, boolean quoted) throws ShellError {
        if (text.startsWith("$((", at)) {
            int end = close(at + 1);
            if (text.charAt(end - 1) != ')') throw new ShellError("missing ))");
            flush(parts, plain, quoted);
            // Variables may be written with or without a dollar sign, so only outputs need parsing here.
            Script inner = new Script("\"" + text.substring(at + 3, end - 1).replace("\"", "") + "\"", depth + 1);
            parts.add(new Sum(inner.word().parts, quoted));
            at = end + 1;
        } else if (text.startsWith("$(", at)) {
            int end = close(at + 1);
            flush(parts, plain, quoted);
            parts.add(new Output(parse(text.substring(at + 2, end), depth + 1), quoted));
            at = end + 1;
        } else {
            int start = at + 1, end = start;
            boolean braces = start < text.length() && text.charAt(start) == '{';
            if (braces) {
                start++;
                end = text.indexOf('}', start);
                if (end < 0) throw new ShellError("missing }");
            } else if (start < text.length() && "?#@*0123456789".indexOf(text.charAt(start)) >= 0) end = start + 1;
            else while (end < text.length() && (Character.isLetterOrDigit(text.charAt(end)) || text.charAt(end) == '_')) end++;
            String name = text.substring(start, end);
            if (braces && !name.matches("[A-Za-z_][A-Za-z0-9_]*|[0-9]+|[?#@*]")) throw new ShellError("${" + name + "}: not supported");
            if (name.isEmpty()) {
                plain.append('$');
                at++;
                return;
            }
            flush(parts, plain, quoted);
            parts.add(new Variable(name, quoted));
            at = braces ? end + 1 : end;
        }
    }

    /** Finds the bracket that closes the one at this position, skipping quoted ones. */
    private int close(int open) throws ShellError {
        int level = 0;
        char quote = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '\'' || c == '"') quote = c;
            else if (c == '(') level++;
            else if (c == ')' && --level == 0) return i;
        }
        throw new ShellError("missing )");
    }
}
