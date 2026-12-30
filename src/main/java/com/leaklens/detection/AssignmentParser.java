package com.leaklens.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.leaklens.scanner.SourceText;

/**
 * Finds named values in source code and configuration files.
 *
 * <p>This is deliberately simpler than a full parser for each language. It recognises the
 * common ways of writing a name next to a literal value.
 */
class AssignmentParser {

    private static final String NAME = "([A-Za-z_$][\\w.$-]{0,79}+)";
    private static final String VALUE = "{1,2000}+";

    /** Matches name = "value", "name": "value" and name: Type = "value". */
    static final Pattern QUOTED = Pattern.compile("(?<![\\w.$-])[\"']?" + NAME
            + "(?:[\"'][ \\t]{0,10}(?:=>|:=|[=:])"
            + "|[ \\t]{0,10}(?::[ \\t]{0,3}\\w{1,20}[ \\t]{0,3})?(?:=>|:=|[=:]))[ \\t]{0,10}"
            + "(?:\"([^\"\\r\\n]" + VALUE + ")\"|'([^'\\r\\n]" + VALUE + ")'|`([^`\\r\\n]" + VALUE + ")`)");

    /** Matches ("name", "value") and {"name", "value"}, but not neighbours in a longer list. */
    static final Pattern PAIR = Pattern.compile("[({\\[][ \\t]{0,10}[\"']" + NAME
            + "[\"'][ \\t]{0,10},[ \\t]{0,10}[\"']([^\"'\\r\\n]" + VALUE + ")[\"']");

    /** Matches name=value and name: value where each entry is on its own line. */
    private static final Pattern UNQUOTED = Pattern.compile("^[ \\t]*+(?:export[ \\t]++|-[ \\t]++)?"
            + NAME + "[ \\t]*+[=:][ \\t]*+([^\\s\"'`#][^\\r\\n]{0,1999}+)", Pattern.MULTILINE);

    /** Matches key="name" value="value" and name="name" value="value". */
    private static final Pattern XML_ATTRIBUTES = Pattern.compile(
            "(?:key|name)=\"" + NAME + "\"\\s{1,20}value=\"([^\"\\r\\n]" + VALUE + ")\"");

    /** Matches &lt;name&gt;value&lt;/... and key="name"&gt;value&lt;/... */
    private static final Pattern XML_ELEMENT = Pattern.compile(
            "(?:<|key=\"|name=\")" + NAME + "\"?>([^<\\r\\n]" + VALUE + ")</");

    /** Matches name string = "value" in Go, name[] = "value" in C and name: &str = "value" in Rust. */
    private static final Pattern TYPED = Pattern.compile("(?<![\\w.$-])" + NAME
            + "(?:[ \\t]{1,10}string|\\[\\d{0,9}\\]"
            + "|[ \\t]{0,3}:[ \\t]{0,3}&(?:'\\w{1,20}[ \\t]{1,3})?\\w{1,20})"
            + "[ \\t]{0,10}=[ \\t]{0,10}\"([^\"\\r\\n]" + VALUE + ")\"");

    /** Matches #define name "value". */
    private static final Pattern DEFINE = Pattern.compile("#[ \\t]{0,10}define[ \\t]{1,10}" + NAME
            + "[ \\t]{1,40}\"([^\"\\r\\n]" + VALUE + ")\"");

    /** Matches name=value in a shell script, where a space ends the value and $ starts a variable. */
    private static final Pattern SHELL = Pattern.compile("^[ \\t]*+"
            + "(?:(?:export|local|readonly|declare|ENV|ARG)[ \\t]++)?" + NAME
            + "=([^\\s\"'`$#;&|()<>][^\\s;&|]{0,1999}+)", Pattern.MULTILINE);

    /** Matches the older form ENV name value of a Dockerfile. */
    private static final Pattern DOCKER_ENV = Pattern.compile("^[ \\t]*+ENV[ \\t]++" + NAME
            + "[ \\t]++([^\\s\"'=$][^\\s]{0,1999}+)", Pattern.MULTILINE);

    /** Matches set name=value and set "name=value", where % and ! start a variable. */
    private static final Pattern BATCH = Pattern.compile("^[ \\t@]*+(?i:set)[ \\t]++\"?" + NAME
            + "=([^\\s\"%!][^\"\\r\\n]{0,1999}+)", Pattern.MULTILINE);

    /** Matches //registry.example/:name=value. */
    private static final Pattern NPM_REGISTRY = Pattern.compile("^[ \\t]*+//[^\\r\\n=]{1,200}:"
            + "([A-Za-z_]\\w{0,79}+)[ \\t]*+=[ \\t]*+([^\\s\"'][^\\r\\n]{0,1999}+)",
            Pattern.MULTILINE);

    /** Matches password value, which can be on two lines. */
    private static final Pattern NETRC =
            Pattern.compile("(?<!\\S)(password)\\s{1,20}(\\S" + VALUE + ")");

    /** Text in double quotes that a script replaces by the value of a variable or command. */
    private static final Pattern VARIABLE = Pattern.compile("^\\$[\\w({:]");

    /** In these files, unquoted text is a literal value. In source code it is an expression. */
    private static final Set<String> UNQUOTED_TYPES =
            Set.of("properties", "env", "yaml", "yml", "config", "txt", "ini", "cfg", "conf",
                    "npmrc", "pypirc");
    private static final Set<String> XML_TYPES = Set.of("xml", "config");
    /** In these files, text in double quotes can contain variables. */
    private static final Set<String> SCRIPT_TYPES =
            Set.of("sh", "bash", "ps1", "psm1", "php", "dockerfile", "groovy", "gradle", "kt", "kts");

    /** The most blanks that the patterns allow in front of a quote. */
    private static final int MOST_BLANKS = 10;

    List<Assignment> parse(SourceText source) {
        String content = source.content();
        String extension = source.file().extension();
        List<Assignment> assignments = new ArrayList<>(
                parseQuoted(content, SCRIPT_TYPES.contains(extension)));
        assignments.addAll(parsePairs(content));
        if (UNQUOTED_TYPES.contains(extension)) {
            assignments.addAll(parseUnquoted(content));
        }
        if (XML_TYPES.contains(extension)) {
            assignments.addAll(parseSimple(XML_ATTRIBUTES, content));
            assignments.addAll(parseSimple(XML_ELEMENT, content));
        }
        for (Pattern pattern : patternsOf(extension)) {
            assignments.addAll(parseSimple(pattern, content));
        }
        return assignments;
    }

    /** Returns what is only written in one kind of file. */
    private static List<Pattern> patternsOf(String extension) {
        return switch (extension) {
            case "go", "rs" -> List.of(TYPED);
            case "c", "h", "cpp", "hpp" -> List.of(TYPED, DEFINE);
            case "sh", "bash" -> List.of(SHELL);
            case "dockerfile" -> List.of(SHELL, DOCKER_ENV);
            case "bat", "cmd" -> List.of(BATCH);
            case "html", "vue" -> List.of(XML_ATTRIBUTES);
            case "npmrc" -> List.of(NPM_REGISTRY);
            case "netrc" -> List.of(NETRC);
            default -> List.of();
        };
    }

    /** @param variables whether text in double quotes can contain variables */
    private static List<Assignment> parseQuoted(String content, boolean variables) {
        List<Assignment> assignments = new ArrayList<>();
        Matcher matcher = QUOTED.matcher(content).useTransparentBounds(true);
        visitLines(content, "=:>", (start, end) -> {
            int position = start;
            while (matcher.region(position, end).find()) {
                int group = matcher.group(2) != null ? 2 : matcher.group(3) != null ? 3 : 4;
                String value = matcher.group(group);
                if (!variables || !isFilledIn(group, value)) {
                    assignments.add(new Assignment(matcher.group(1), value, matcher.start(group)));
                }
                // Continue at the value's opening quote, because a value can also be the next
                // name, as in kind: "password": "x".
                position = matcher.start(group) - 1;
            }
        });
        return assignments;
    }

    private static List<Assignment> parsePairs(String content) {
        List<Assignment> assignments = new ArrayList<>();
        Matcher matcher = PAIR.matcher(content);
        visitLines(content, "({[", (start, end) -> {
            matcher.region(start, end);
            while (matcher.find()) {
                assignments.add(new Assignment(matcher.group(1), matcher.group(2),
                        matcher.start(2)));
            }
        });
        return assignments;
    }

    @FunctionalInterface
    private interface LineVisitor {
        void visit(int start, int end);
    }

    /**
     * Visits each line with a quote right after one of the characters, apart from blanks. A match
     * of QUOTED or PAIR needs that and never leaves its line. Most lines do not have it, and
     * trying the patterns there took more than half of the time of a scan.
     */
    private static void visitLines(String content, String before, LineVisitor visitor) {
        int lineStart = 0;
        for (int i = 0; i < content.length(); i++) {
            char character = content.charAt(i);
            if (character == '\n' || character == '\r') {
                lineStart = i + 1;
            } else if ((character == '"' || character == '\'' || character == '`')
                    && follows(content, lineStart, i, before)) {
                int end = i;
                while (end < content.length() && content.charAt(end) != '\n'
                        && content.charAt(end) != '\r') {
                    end++;
                }
                visitor.visit(lineStart, end);
                i = end - 1; // The next character ends the line.
            }
        }
    }

    private static boolean follows(String content, int lineStart, int quote, String before) {
        int i = quote - 1;
        while (i >= lineStart && quote - i <= MOST_BLANKS
                && (content.charAt(i) == ' ' || content.charAt(i) == '\t')) {
            i--;
        }
        return i >= lineStart && before.indexOf(content.charAt(i)) >= 0;
    }

    /** Whether a script replaces the text. Backquotes run a command, and single quotes do nothing. */
    private static boolean isFilledIn(int group, String value) {
        return group == 4 || group == 2 && VARIABLE.matcher(value).find();
    }

    private static List<Assignment> parseUnquoted(String content) {
        List<Assignment> assignments = new ArrayList<>();
        Matcher matcher = UNQUOTED.matcher(content);
        while (matcher.find()) {
            String value = matcher.group(2);
            int comment = value.indexOf(" #");
            if (comment >= 0) {
                value = value.substring(0, comment);
            }
            assignments.add(new Assignment(matcher.group(1), value.stripTrailing(), matcher.start(2)));
        }
        return assignments;
    }

    private static List<Assignment> parseSimple(Pattern pattern, String content) {
        List<Assignment> assignments = new ArrayList<>();
        Matcher matcher = pattern.matcher(content);
        while (matcher.find()) {
            assignments.add(new Assignment(matcher.group(1), matcher.group(2), matcher.start(2)));
        }
        return assignments;
    }
}
