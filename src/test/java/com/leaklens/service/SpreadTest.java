package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.leaklens.model.BlastRadius;
import com.leaklens.model.CodeLocation;
import com.leaklens.model.CredentialType;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureEventKind;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Finding;
import com.leaklens.model.GitCommit;
import com.leaklens.model.GitRef;
import com.leaklens.model.GitRefKind;
import com.leaklens.model.Investigation;
import com.leaklens.model.InvestigationScope;
import com.leaklens.model.LineageGraph;
import com.leaklens.model.LineageNode;
import com.leaklens.model.LineageNodeKind;
import com.leaklens.model.Project;
import com.leaklens.model.RefExposure;
import com.leaklens.model.RiskFactor;

/** Checks the lineage graph and the blast radius with timelines that are easy to follow. */
class SpreadTest {

    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant NOW = Instant.parse("2026-03-02T00:00:00Z");

    private final SecretLineageService lineage = new SecretLineageService();
    private final BlastRadiusService radius = new BlastRadiusService();

    @Test
    void connectsOnlyWhatTheTimelineSays() {
        ExposureTimeline chosen = timeline("a", List.of(
                event(1, ExposureEventKind.INTRODUCED, "a.yml"),
                event(2, ExposureEventKind.MOVED, "b.yml")),
                List.of(new CodeLocation("b.yml", 3, false)), 2);
        ExposureTimeline sameFile = timeline("b",
                List.of(event(1, ExposureEventKind.INTRODUCED, "a.yml")), List.of(), 1);
        ExposureTimeline unrelated = timeline("c",
                List.of(event(1, ExposureEventKind.INTRODUCED, "z.yml")), List.of(), 1);

        LineageGraph graph = lineage.trace(investigation(chosen, sameFile, unrelated), chosen, 10);

        assertEquals(List.of("COMMIT 1111111111", "COMMIT 2222222222", "FILE b.yml", "FILE a.yml",
                "CREDENTIAL aaaaaaaa Password", "CREDENTIAL bbbbbbbb Password", "REF main",
                "REF v1"), graph.nodes().stream().map(node -> node.kind() + " " + node.label())
                .toList());
        Set<String> ids = Set.copyOf(graph.nodes().stream().map(LineageNode::id).toList());
        assertTrue(graph.links().stream()
                .allMatch(link -> ids.contains(link.from()) && ids.contains(link.to())));
        // Two events, two files, one shared file and two names.
        assertEquals(7, graph.links().size());
        assertTrue(graph.omitted().isEmpty());
    }

    @Test
    void leavesOutTheLeastImportantCommits() {
        List<ExposureEvent> events = new ArrayList<>();
        events.add(event(1, ExposureEventKind.INTRODUCED, "a.yml"));
        for (int i = 2; i < 9; i++) {
            events.add(event(i, ExposureEventKind.CHANGED, "a.yml"));
        }
        events.add(event(9, ExposureEventKind.REMOVED, "a.yml"));
        ExposureTimeline chosen = timeline("a", events, List.of(), 8);

        LineageGraph graph = lineage.trace(investigation(chosen), chosen, 3);

        assertEquals(List.of("1111111111", "2222222222", "9999999999"), graph.nodes().stream()
                .filter(node -> node.kind() == LineageNodeKind.COMMIT)
                .map(LineageNode::label).toList());
        assertEquals(Map.of(LineageNodeKind.COMMIT, 6), graph.omitted());
    }

    @Test
    void explainsEveryPoint() {
        ExposureTimeline timeline = timeline("a",
                List.of(event(1, ExposureEventKind.INTRODUCED, "conf/.env.production")),
                List.of(new CodeLocation("conf/.env.production", 1, false)), 12);

        BlastRadius result = radius.assess(timeline, NOW);

        assertEquals(List.of("Current code 20/20", "Files 5/15", "Branches and tags 5/15",
                "Git history 15/15", "Deployment files 15/15", "Commits 6/10", "Duration 6/10"),
                result.factors().stream().map(factor -> factor.name() + " " + factor.points() + "/"
                        + factor.maximum()).toList());
        assertEquals(72, result.score());
        assertEquals("Wide", result.level());
        assertEquals(100, result.factors().stream().mapToInt(RiskFactor::maximum).sum());
        assertTrue(result.factors().getLast().explanation().startsWith("59 days"));
        assertEquals("2 branches or tags lead to it", result.factors().get(2).explanation());
        assertFalse(result.toString().toLowerCase().contains("compromise"));
    }

    @Test
    void doesNotGuessWhatIsUnknown() {
        ExposureTimeline uncommitted = new ExposureTimeline("a".repeat(64),
                CredentialType.PASSWORD, Finding.MASK, List.of(), 0, Optional.empty(), List.of(),
                List.of(new CodeLocation("Main.java", 1, false)), Optional.empty());
        BlastRadius result = radius.assess(uncommitted, NOW);
        assertEquals(25, result.score());
        assertEquals("it was never committed", result.factors().getLast().explanation());

        // A removal that claims to be older than the introduction proves nothing.
        ExposureTimeline impossible = timeline("a", List.of(
                event(5, ExposureEventKind.INTRODUCED, "a.txt"),
                event(2, ExposureEventKind.REMOVED, "a.txt")), List.of(), 1);
        assertEquals(0, radius.assess(impossible, NOW).factors().getLast().points());
    }

    private static ExposureEvent event(int number, ExposureEventKind kind, String path) {
        GitCommit commit = new GitCommit(String.valueOf(number).repeat(40), List.of(), "", "",
                Optional.empty(), Optional.of(START.plusSeconds(number * 60L)));
        return new ExposureEvent(kind, commit, path, "", 1, 1, false, "");
    }

    private static ExposureTimeline timeline(String letter, List<ExposureEvent> events,
            List<CodeLocation> current, int commits) {
        return new ExposureTimeline(letter.repeat(64), CredentialType.PASSWORD, Finding.MASK,
                events, commits, Optional.of(events.getLast().commit()), List.of(
                        new RefExposure(new GitRef("v1", GitRefKind.TAG, "1".repeat(40)), false),
                        new RefExposure(new GitRef("main", GitRefKind.BRANCH, "2".repeat(40)), true)),
                current, Optional.empty());
    }

    private static Investigation investigation(ExposureTimeline... timelines) {
        return new Investigation(new Project("shop", Path.of("shop")), START, NOW,
                new InvestigationScope(Set.of("yml"), Set.of(), 1), "main", 9, 9, Map.of(),
                List.of(timelines));
    }
}
