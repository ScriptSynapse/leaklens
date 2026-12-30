package com.leaklens.model;

/**
 * One thing in a lineage graph.
 *
 * @param id     unique within its graph
 * @param kind   what it stands for
 * @param label  short text to show
 * @param detail what is known about it
 * @param active whether the credential is there now: in a current file, or in the newest commit
 *               of a branch
 */
public record LineageNode(String id, LineageNodeKind kind, String label, String detail,
        boolean active) {
}
