package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The parts of a script, and the parser that finds them. */
final class Script {
    /** Part of a word. Unquoted values are split at spaces, and unquoted text may hold * and ?. */
    sealed interface Part {
        boolean quoted();
    }

    record Text(String text, boolean quoted) implements Part {}

    /**
     * @param index which one of a list, or null
     * @param count whether it stands for the length instead
     * @param change how braces change the value, or null
     */
    record Variable(String name, List<Part> index, boolean count, Change change, boolean quoted) implements Part {
        /** Whether it stands for all of a list, each one a word of its own if quoted. */
        boolean all() { return name.equals("@") || index != null && index.size() == 1 && index.getFirst() instanceof Text t && t.text.equals("@"); }
    }

    /** What stands after the name in {@code ${name:-other}}, {@code ${name%pattern}} and so on. */
    record Change(String sign, List<Part> first, List<Part> second) {}

    record Output(Node script, boolean quoted) implements Part {}

    record Sum(List<Part> expression, boolean quoted) implements Part {}

    record Word(List<Part> parts) {
        /** The word itself if nothing in it is quoted or replaced, and otherwise null. */
        String plain() { return parts.size() == 1 && parts.getFirst() instanceof Text t && !t.quoted ? t.text : null; }
    }

    /** @param kind one of {@code <}, {@code >} and {@code >>} */
    record Redirect(String kind, Word file) {}

    /**
     * @param index which one of a list to set, or null
     * @param list the values of a list, or null for a single value
     * @param add whether it goes behind what is there
     */
    record Assign(String name, List<Part> index, Word value, List<Word> list, boolean add) {}

    sealed interface Node {}

    record Command(List<Assign> assigns, List<Word> words, List<Redirect> redirects) implements Node {}

    record Pipe(List<Node> stages, boolean negate) implements Node {}

    /** @param when run the right side only after success (true) or failure (false) */
    record Chain(Node left, Node right, boolean when) implements Node {}

    record Sequence(List<Node> steps) implements Node {}

    record If(Node test, Node then, Node otherwise) implements Node {}

    record While(Node test, Node body, boolean until) implements Node {}

    record For(String name, List<Word> words, Node body) implements Node {}

    record Case(Word subject, List<Choice> choices) implements Node {}

    record Choice(List<Word> patterns, Node body) {}

    record Function(String name, Node body) implements Node {}

    /** @param text what it was written as, for the list of jobs */
    record Background(Node inner, String text) implements Node {}

    record Redirected(Node inner, List<Redirect> redirects) implements Node {}

    private static final int MAX_DEPTH = 40;
    private static final Set<String> CLOSERS = Set.of("then", "elif", "else", "fi", "do", "done", "esac", "}");

    private static final String NAME = "[A-Za-z_][A-Za-z0-9_]*";
    private static final Pattern FUNCTION = Pattern.compile("(?:function[ \\t]+([A-Za-z_][\\w-]*)[ \\t]*(?:\\(\\))?|([A-Za-z_][\\w-]*)[ \\t]*\\(\\))\\s*(?=\\{)");
    /** Signs that change a variable in braces, longest first. */
    private static final List<String> CHANGES = List.of(":-", ":=", ":+", "##", "#", "%%", "%", "//", "/", "^^", ",,", ":");

    private static final Pattern BRACES = Pattern.compile("(" + NAME + "|[0-9]+|[?#@*$!])(?:\\[([^]]+)])?(.*)", Pattern.DOTALL);
    private static final int MAX_TEXT = 20_000;

    private String text;
    private final int depth;
    /** Short names for the starts of commands. */
    private final Map<String, String> aliases;
    private int at;
    /** Whether a closing bracket ends a word. */
    private boolean brackets;

    private Script(String text, int depth, Map<String, String> aliases) throws ShellError {
        if (depth > MAX_DEPTH) throw new ShellError("too deeply nested");
        this.text = text;
        this.depth = depth;
        this.aliases = aliases;
    }

    static Node parse(String text) throws ShellError { return parse(text, Map.of()); }

    /** Errors in a text of several lines say which one. */
    static Node parse(String text, Map<String, String> aliases) throws ShellError {
        Script script = new Script(text.replace("\r", ""), 0, aliases);
        try {
            return script.all();
        } catch (ShellError e) {
            String before = script.text.substring(0, Math.min(script.at, script.text.length())).stripTrailing();
            if (script.text.strip().indexOf('\n') < 0) throw e;
            throw new ShellError("line " + (before.chars().filter(c -> c == '\n').count() + 1) + ": " + e.getMessage());
        }
    }

    private static Node inner(String text, int depth) throws ShellError { return new Script(text, depth, Map.of()).all(); }

    private Node all() throws ShellError {
        Node node = sequence(0);
        if (at < text.length()) throw new ShellError("syntax error near " + rest());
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
            if (text.startsWith(";;", at)) return new Sequence(steps);
            if (peek() == '\n' || peek() == ';') {
                at++;
                continue;
            }
            if (peek() == 0 || CLOSERS.contains(glance())) return new Sequence(steps);
            int start = at;
            Node step = chain(nested);
            spaces();
            if (peek() == '&') {
                step = new Background(step, text.substring(start, at).strip());
                at++;
                steps.add(step);
                continue;
            }
            steps.add(step);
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
                if (!name.matches(NAME)) throw new ShellError("syntax error: for needs a name, not " + rest());
                at += name.length();
                expect("in", "for " + name);
                List<Word> words = new ArrayList<>();
                for (spaces(); peek() != 0 && peek() != ';' && peek() != '\n'; spaces()) words.add(word());
                while (peek() == ';' || peek() == '\n' || peek() == ' ') at++;
                yield new For(name, words, body(nested));
            }
            case "case" -> {
                at += 4;
                yield choices(nested);
            }
            case "{" -> {
                at++;
                Node body = sequence(nested + 1);
                expect("}", "{");
                yield body;
            }
            default -> function(nested);
        };
        if (block != null) {
            List<Redirect> redirects = new ArrayList<>();
            while (redirect(redirects)) spaces();
            return redirects.isEmpty() ? block : new Redirected(block, redirects);
        }
        Set<String> used = new HashSet<>();
        for (String name = glance(); aliases.containsKey(name) && used.add(name); name = glance()) {
            text = text.substring(0, at) + aliases.get(name) + text.substring(at + name.length());
            if (text.length() > MAX_TEXT) throw new ShellError(name + ": alias too long");
        }
        List<Assign> assigns = new ArrayList<>();
        List<Word> words = new ArrayList<>();
        List<Redirect> redirects = new ArrayList<>();
        for (spaces(); peek() != 0 && "\n;|&".indexOf(peek()) < 0; spaces()) {
            if (redirect(redirects)) continue;
            Assign assign = words.isEmpty() ? assign() : null;
            if (assign != null) assigns.add(assign);
            else words.add(word());
        }
        if (assigns.isEmpty() && words.isEmpty() && redirects.isEmpty()) throw new ShellError("syntax error near " + rest());
        return new Command(assigns, words, redirects);
    }

    /** Something like {@code name=value}, {@code name[1]=value} or {@code name+=(a b)}, or null. */
    private Assign assign() throws ShellError {
        int start = at, end = at;
        while (end < text.length() && (Character.isLetterOrDigit(text.charAt(end)) || text.charAt(end) == '_')) end++;
        String name = text.substring(at, end);
        if (!name.matches(NAME) || end == text.length()) return null;
        List<Part> index = null;
        if (text.charAt(end) == '[') {
            int close = text.indexOf(']', end);
            if (close < 0 || !text.startsWith("=", close + 1) && !text.startsWith("+=", close + 1)) return null;
            index = quoted(text.substring(end + 1, close));
            end = close + 1;
        }
        boolean add = text.startsWith("+=", end);
        if (!add && text.charAt(end) != '=') return null;
        at = end + (add ? 2 : 1);
        if (peek() == '(' && index == null) {
            at++;
            List<Word> list = new ArrayList<>();
            boolean before = brackets;
            brackets = true;
            for (gap(); peek() != ')'; gap()) {
                if (peek() == 0) throw new ShellError("missing ) after " + text.substring(start, end));
                list.add(word());
            }
            brackets = before;
            at++;
            return new Assign(name, null, null, list, add);
        }
        boolean empty = peek() == 0 || " \t\n;|&".indexOf(peek()) >= 0;
        return new Assign(name, index, empty ? new Word(List.of()) : word(), null, add);
    }

    /** Skips spaces and line breaks. */
    private void gap() {
        for (spaces(); peek() == '\n'; spaces()) at++;
    }

    /** What a text becomes between double quotes. */
    private List<Part> quoted(String inside) throws ShellError { return new Script("\"" + inside.replace("\"", "") + "\"", depth + 1, Map.of()).word().parts.stream().filter(p -> !(p instanceof Text t && t.text.isEmpty())).toList(); }

    private Node function(int nested) throws ShellError {
        Matcher matcher = FUNCTION.matcher(text).region(at, text.length());
        if (!matcher.lookingAt()) return null;
        String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
        at = matcher.end() + 1;
        Node body = sequence(nested + 1);
        expect("}", "the function " + name);
        return new Function(name, body);
    }

    private Node choices(int nested) throws ShellError {
        spaces();
        Word subject = word();
        gap();
        expect("in", "case");
        List<Choice> choices = new ArrayList<>();
        for (gap(); !glance().equals("esac"); gap()) {
            if (peek() == 0) throw new ShellError("syntax error: expected esac after case, not the end");
            if (peek() == '(') at++;
            boolean before = brackets;
            brackets = true;
            List<Word> patterns = new ArrayList<>();
            do {
                spaces();
                patterns.add(word());
            } while (take("|"));
            brackets = before;
            if (!take(")")) throw new ShellError("syntax error: expected ) after a pattern, not " + rest());
            choices.add(new Choice(patterns, sequence(nested + 1)));
            take(";;");
        }
        expect("esac", "case");
        return new Case(subject, choices);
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
        while (peek() != 0 && " \t\n;|&<>".indexOf(peek()) < 0 && !(peek() == ')' && brackets)) {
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
            parts.add(new Sum(quoted(text.substring(at + 3, end - 1)), quoted));
            at = end + 1;
        } else if (text.startsWith("$(", at)) {
            int end = close(at + 1);
            flush(parts, plain, quoted);
            parts.add(new Output(inner(text.substring(at + 2, end), depth + 1), quoted));
            at = end + 1;
        } else {
            int start = at + 1, end = start;
            if (start < text.length() && text.charAt(start) == '{') {
                flush(parts, plain, quoted);
                parts.add(braces(quoted));
                return;
            }
            if (start < text.length() && "?#@*$!0123456789".indexOf(text.charAt(start)) >= 0) end = start + 1;
            else while (end < text.length() && (Character.isLetterOrDigit(text.charAt(end)) || text.charAt(end) == '_')) end++;
            if (end == start) {
                plain.append('$');
                at++;
                return;
            }
            flush(parts, plain, quoted);
            parts.add(new Variable(text.substring(start, end), null, false, null, quoted));
            at = end;
        }
    }

    /** A variable in braces, from the dollar sign on. */
    private Variable braces(boolean quoted) throws ShellError {
        int from = at + 2, end = from, level = 1;
        for (; end < text.length(); end++) {
            if (text.charAt(end) == '{') level++;
            if (text.charAt(end) == '}' && --level == 0) break;
        }
        if (end >= text.length()) throw new ShellError("missing }");
        String inside = text.substring(from, end);
        at = end + 1;
        boolean count = inside.length() > 1 && inside.startsWith("#");
        Matcher matcher = BRACES.matcher(count ? inside.substring(1) : inside);
        if (!matcher.matches()) throw new ShellError("${" + inside + "}: not supported");
        String name = matcher.group(1).equals("*") ? "@" : matcher.group(1), index = matcher.group(2), rest = matcher.group(3);
        Change change = null;
        if (!rest.isEmpty()) {
            String sign = CHANGES.stream().filter(rest::startsWith).findFirst().orElse(null);
            if (sign == null || count) throw new ShellError("${" + inside + "}: not supported");
            String first = rest.substring(sign.length()), second = "";
            int split = sign.startsWith("/") ? first.indexOf('/') : sign.equals(":") ? first.indexOf(':') : -1;
            boolean two = split >= 0;
            if (two) {
                second = first.substring(split + 1);
                first = first.substring(0, split);
            }
            change = new Change(sign, quoted(first), two ? quoted(second) : null);
        }
        return new Variable(name, index == null ? null : quoted(index.equals("*") ? "@" : index), count, change, quoted);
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
