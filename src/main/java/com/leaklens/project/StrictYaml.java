package com.leaklens.project;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.api.lowlevel.Compose;
import org.snakeyaml.engine.v2.exceptions.MarkedYamlEngineException;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.Node;
import org.snakeyaml.engine.v2.nodes.NodeTuple;
import org.snakeyaml.engine.v2.nodes.ScalarNode;
import org.snakeyaml.engine.v2.nodes.SequenceNode;
import org.snakeyaml.engine.v2.nodes.Tag;

import com.leaklens.exception.ConfigException;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.SourceReader;

/**
 * One value in a YAML or JSON file. Everything that is not expected is refused, together with its
 * line. Nothing is turned into a Java object, and messages never quote the file.
 */
final class StrictYaml {

    private static final String SUGGESTION = "Nothing was scanned. The guide for the command line "
            + "describes this file.";

    private final String file;
    private final Node node;

    private StrictYaml(String file, Node node) {
        this.file = file;
        this.node = node;
    }

    /**
     * Reads a file, but not through a link, which could lead out of the project.
     *
     * @param name how messages call the file
     */
    static StrictYaml read(Path path, String name, int maximumBytes) throws ConfigException {
        byte[] bytes;
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw problem(name, " is a link or folder, and not a file.");
        }
        try (InputStream input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            bytes = input.readNBytes(maximumBytes + 1);
        } catch (IOException e) {
            throw problem(name, " could not be read.");
        }
        if (bytes.length > maximumBytes) {
            throw problem(name, " is too large.");
        }
        // Windows tools can write UTF-16 or a marker at the start, as in any other file.
        return parse(SourceReader.decode(
                new SourceFile(path, name, "yml", bytes.length), bytes).content(), name);
    }

    static StrictYaml parse(String text, String name) throws ConfigException {
        try {
            Optional<Node> root = new Compose(LoadSettings.builder()
                    .setCodePointLimit(Integer.MAX_VALUE).build()).composeString(text);
            if (root.isEmpty()) {
                throw problem(name, " is empty.");
            }
            return new StrictYaml(name, root.get());
        } catch (MarkedYamlEngineException e) {
            throw problem(name, e.getProblemMark().map(mark -> ", line " + (mark.getLine() + 1))
                    .orElse("") + ": this is not valid YAML.");
        } catch (YamlEngineException e) {
            throw problem(name, " is not valid YAML.");
        } catch (StackOverflowError e) {
            throw problem(name, " has too many levels.");
        }
    }

    private static ConfigException problem(String name, String text) {
        return new ConfigException(name + text, SUGGESTION);
    }

    int line() {
        return node.getStartMark().map(mark -> mark.getLine() + 1).orElse(1);
    }

    /** Creates an error that names this line. */
    ConfigException error(String text) {
        return problem(file, ", line " + line() + ": " + text);
    }

    /** Returns the values by their keys, which can only be one of these. */
    Map<String, StrictYaml> map(Set<String> required, Set<String> optional) throws ConfigException {
        Map<String, StrictYaml> values = entries();
        for (Map.Entry<String, StrictYaml> entry : values.entrySet()) {
            if (!required.contains(entry.getKey()) && !optional.contains(entry.getKey())) {
                throw entry.getValue().error("the key before this value is not known. Possible are: "
                        + String.join(", ", Stream.concat(required.stream(),
                                optional.stream()).sorted().toList()) + ".");
            }
        }
        for (String key : required.stream().sorted().toList()) {
            if (!values.containsKey(key)) {
                throw error("the key \"" + key + "\" is missing.");
            }
        }
        return values;
    }

    /** Returns the values by their keys, whatever those are. */
    Map<String, StrictYaml> entries() throws ConfigException {
        refuseAnchor();
        if (!(node instanceof MappingNode mapping) || !node.getTag().equals(Tag.MAP)) {
            throw error("expected keys with values here.");
        }
        Map<String, StrictYaml> values = new LinkedHashMap<>();
        for (NodeTuple entry : mapping.getValue()) {
            String key = new StrictYaml(file, entry.getKeyNode()).text(200);
            if (values.put(key, new StrictYaml(file, entry.getValueNode())) != null) {
                throw new StrictYaml(file, entry.getKeyNode()).error("this key is used twice.");
            }
        }
        return values;
    }

    List<StrictYaml> list(int maximum) throws ConfigException {
        refuseAnchor();
        if (!(node instanceof SequenceNode sequence) || !node.getTag().equals(Tag.SEQ)) {
            throw error("expected a list here.");
        }
        if (sequence.getValue().size() > maximum) {
            throw error("this list has more than " + maximum + " entries.");
        }
        return sequence.getValue().stream().map(item -> new StrictYaml(file, item)).toList();
    }

    String text(int maximumLength) throws ConfigException {
        String value = scalar(Tag.STR, "expected text here. Put it in quotes if necessary.").strip();
        if (value.isEmpty()) {
            throw error("this text is empty.");
        }
        if (value.length() > maximumLength) {
            throw error("this text has more than " + maximumLength + " characters.");
        }
        return value;
    }

    int number(int minimum, int maximum) throws ConfigException {
        String message = minimum == maximum ? "expected the number " + minimum + " here."
                : "expected a whole number from " + minimum + " to " + maximum + " here.";
        try {
            int value = Integer.parseInt(scalar(Tag.INT, message));
            if (value >= minimum && value <= maximum) {
                return value;
            }
        } catch (NumberFormatException e) {
            // Reported below, like a number outside the range.
        }
        throw error(message);
    }

    private String scalar(Tag tag, String message) throws ConfigException {
        refuseAnchor();
        if (!(node instanceof ScalarNode scalar) || !node.getTag().equals(tag)) {
            throw error(message);
        }
        return scalar.getValue();
    }

    /** With these, a small file can stand for an enormous one. */
    private void refuseAnchor() throws ConfigException {
        if (node.getAnchor().isPresent()) {
            throw error("anchors (&) are not supported.");
        }
    }
}
