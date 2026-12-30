package com.leaklens.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.leaklens.model.CodeLocation;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureEventKind;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Investigation;
import com.leaklens.model.LineageGraph;
import com.leaklens.model.LineageLink;
import com.leaklens.model.LineageNode;
import com.leaklens.model.LineageNodeKind;
import com.leaklens.model.RefExposure;
import com.leaklens.util.Formats;

/** Connects a credential with everything an investigation found it in. */
public class SecretLineageService {

    /** These events explain how a credential spread. The others only repeat that it is there. */
    private static final Set<ExposureEventKind> IMPORTANT = EnumSet.complementOf(
            EnumSet.of(ExposureEventKind.CHANGED, ExposureEventKind.UNCHECKED));

    /**
     * Builds the graph of one credential.
     *
     * @param maximum most nodes of each kind. The most important ones are kept
     */
    public LineageGraph trace(Investigation investigation, ExposureTimeline timeline,
            int maximum) {
        Map<LineageNodeKind, Integer> omitted = new EnumMap<>(LineageNodeKind.class);
        List<LineageNode> nodes = new ArrayList<>();
        nodes.addAll(limit(commits(timeline), maximum, omitted));
        nodes.addAll(limit(files(timeline), maximum, omitted));
        nodes.add(credential(timeline, true));
        nodes.addAll(limit(related(investigation, timeline), maximum, omitted));
        nodes.addAll(limit(refs(timeline), maximum, omitted));

        Set<String> shown = nodes.stream().map(LineageNode::id).collect(Collectors.toSet());
        List<LineageLink> links = links(investigation, timeline).stream()
                .filter(link -> shown.contains(link.from()) && shown.contains(link.to())).toList();
        return new LineageGraph(nodes, links, omitted);
    }

    /** The nodes arrive with the most important ones first, and are shown in natural order. */
    private static List<LineageNode> limit(Map<LineageNode, Integer> order, int maximum,
            Map<LineageNodeKind, Integer> omitted) {
        List<LineageNode> kept = order.keySet().stream().limit(maximum)
                .sorted(Comparator.comparing(order::get)).toList();
        if (order.size() > maximum) {
            omitted.merge(kept.getFirst().kind(), order.size() - maximum, Integer::sum);
        }
        return kept;
    }

    private static Map<LineageNode, Integer> commits(ExposureTimeline timeline) {
        Map<String, List<ExposureEvent>> byCommit = timeline.events().stream().collect(
                Collectors.groupingBy(event -> event.commit().hash(), LinkedHashMap::new,
                        Collectors.toList()));
        Map<LineageNode, Integer> important = new LinkedHashMap<>();
        Map<LineageNode, Integer> others = new LinkedHashMap<>();
        int position = 0;
        for (List<ExposureEvent> events : byCommit.values()) {
            var commit = events.getFirst().commit();
            LineageNode node = new LineageNode(commitId(events.getFirst()), LineageNodeKind.COMMIT,
                    commit.shortHash(), events.stream()
                            .map(event -> event.kind().displayName() + ": " + event.relativePath())
                            .collect(Collectors.joining("\n", "Commit " + commit.hash()
                                    + commit.committedAt().map(time -> "\nDated "
                                            + Formats.dateTime(time)).orElse("\nNo date")
                                    + "\n", "")), false);
            boolean matters = events.stream().anyMatch(event -> IMPORTANT.contains(event.kind()));
            (matters ? important : others).put(node, position++);
        }
        important.putAll(others);
        return important;
    }

    private static Map<LineageNode, Integer> files(ExposureTimeline timeline) {
        Set<String> current = timeline.current().stream().map(CodeLocation::relativePath)
                .collect(Collectors.toSet());
        Map<LineageNode, Integer> files = new LinkedHashMap<>();
        for (String path : timeline.paths()) {
            boolean active = current.contains(path);
            files.put(new LineageNode(fileId(path), LineageNodeKind.FILE, path,
                    active ? path + "\nContains the credential now"
                            : path + "\nOnly older versions contained the credential", active),
                    files.size());
        }
        return files;
    }

    private static LineageNode credential(ExposureTimeline timeline, boolean chosen) {
        return new LineageNode(credentialId(timeline), LineageNodeKind.CREDENTIAL,
                timeline.type().displayName() + " " + timeline.reference(),
                timeline.maskedPreview() + (chosen ? "\nThe chosen credential"
                        : "\nAnother credential in the same file"), timeline.inCurrentFiles());
    }

    /** Other credentials that were ever in one of the same files. */
    private static Map<LineageNode, Integer> related(Investigation investigation,
            ExposureTimeline timeline) {
        Set<String> paths = new HashSet<>(timeline.paths());
        Map<LineageNode, Integer> related = new LinkedHashMap<>();
        for (ExposureTimeline other : investigation.timelines()) {
            if (!other.fingerprint().equals(timeline.fingerprint())
                    && other.paths().stream().anyMatch(paths::contains)) {
                related.put(credential(other, false), related.size());
            }
        }
        return related;
    }

    private static Map<LineageNode, Integer> refs(ExposureTimeline timeline) {
        Map<LineageNode, Integer> refs = new LinkedHashMap<>();
        timeline.refs().stream().sorted(Comparator.comparing(RefExposure::atTip).reversed())
                .forEach(ref -> refs.put(new LineageNode(refId(ref), LineageNodeKind.REF,
                        ref.ref().name(), ref.ref().kind().displayName() + " " + ref.ref().name()
                                + (ref.atTip() ? "\nIts newest commit contains the credential"
                                        : "\nOnly older commits behind it contain the credential"),
                        ref.atTip()), refs.size()));
        return refs;
    }

    private static List<LineageLink> links(Investigation investigation,
            ExposureTimeline timeline) {
        List<LineageLink> links = new ArrayList<>();
        for (ExposureEvent event : timeline.events()) {
            links.add(new LineageLink(commitId(event), fileId(event.relativePath()),
                    event.kind().displayName(), "Commit " + event.commit().shortHash()
                            + (event.lineNumber() == 0 ? "" : ", line " + event.lineNumber())));
        }
        for (String path : timeline.paths()) {
            boolean current = timeline.current().stream()
                    .anyMatch(location -> location.relativePath().equals(path));
            links.add(new LineageLink(fileId(path), credentialId(timeline),
                    current ? "Contains" : "Contained", path));
            for (ExposureTimeline other : investigation.timelines()) {
                if (!other.fingerprint().equals(timeline.fingerprint())
                        && other.paths().contains(path)) {
                    links.add(new LineageLink(fileId(path), credentialId(other),
                            "Also contains or contained", path));
                }
            }
        }
        for (RefExposure ref : timeline.refs()) {
            links.add(new LineageLink(credentialId(timeline), refId(ref),
                    ref.atTip() ? "In the newest commit of" : "In the history of",
                    "Commit " + ref.ref().commit()));
        }
        return links;
    }

    private static String commitId(ExposureEvent event) {
        return "commit:" + event.commit().hash();
    }

    private static String fileId(String path) {
        return "file:" + path;
    }

    private static String credentialId(ExposureTimeline timeline) {
        return "credential:" + timeline.fingerprint();
    }

    private static String refId(RefExposure ref) {
        return "ref:" + ref.ref().kind() + ":" + ref.ref().name();
    }
}
