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
    private static final Pattern QUOTED = Pattern.compile("(?<![\\w.$-])[\"']?" + NAME
            + "(?:[\"'][ \\t]{0,10}(?:=>|:=|[=:])"
            + "|[ \\t]{0,10}(?::[ \\t]{0,3}\\w{1,20}[ \\t]{0,3})?(?:=>|:=|[=:]))[ \\t]{0,10}"
            + "(?:\"([^\"\\r\\n]" + VALUE + ")\"|'([^'\\r\\n]" + VALUE + ")'|`([^`\\r\\n]" + VALUE + ")`)");

    /** Matches ("name", "value") and {"name", "value"}, but not neighbours in a longer list. */
    private static final Pattern PAIR = Pattern.compile("[({\\[][ \\t]{0,10}[\"']" + NAME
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

    /** In these files, unquoted text is a literal value. In source code it is an expression. */
    private static final Set<String> UNQUOTED_TYPES =
            Set.of("properties", "env", "yaml", "yml", "config", "txt");
    private static final Set<String> XML_TYPES = Set.of("xml", "config");

    List<Assignment> parse(SourceText source) {
        String content = source.content();
        String extension = source.file().extension();
        List<Assignment> assignments = new ArrayList<>(parseQuoted(content));
        assignments.addAll(parseSimple(PAIR, content));
        if (UNQUOTED_TYPES.contains(extension)) {
            assignments.addAll(parseUnquoted(content));
        }
        if (XML_TYPES.contains(extension)) {
            assignments.addAll(parseSimple(XML_ATTRIBUTES, content));
            assignments.addAll(parseSimple(XML_ELEMENT, content));
        }
        return assignments;
    }

    private static List<Assignment> parseQuoted(String content) {
        List<Assignment> assignments = new ArrayList<>();
        Matcher matcher = QUOTED.matcher(content);
        int position = 0;
        while (matcher.find(position)) {
            int group = matcher.group(2) != null ? 2 : matcher.group(3) != null ? 3 : 4;
            assignments.add(new Assignment(matcher.group(1), matcher.group(group), matcher.start(group)));
            // Continue at the value's opening quote, because a value can also be the next name,
            // as in kind: "password": "x".
            position = matcher.start(group) - 1;
        }
        return assignments;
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
