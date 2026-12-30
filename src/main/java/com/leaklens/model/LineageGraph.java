package com.leaklens.model;

import java.util.List;
import java.util.Map;

/**
 * How one credential is connected with commits, files, branches and other credentials.
 *
 * @param nodes   grouped by kind, in display order
 * @param links   relationships, each backed by a commit, file or branch
 * @param omitted how many nodes of a kind were left out to keep the graph readable
 */
public record LineageGraph(List<LineageNode> nodes, List<LineageLink> links,
        Map<LineageNodeKind, Integer> omitted) {

    public LineageGraph {
        nodes = List.copyOf(nodes);
        links = List.copyOf(links);
        omitted = Map.copyOf(omitted);
    }
}
