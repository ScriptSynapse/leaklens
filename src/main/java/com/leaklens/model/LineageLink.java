package com.leaklens.model;

/**
 * A relationship between two nodes.
 *
 * @param from     id of a node
 * @param to       id of another node
 * @param relation what connects them
 * @param evidence where this can be checked in the repository
 */
public record LineageLink(String from, String to, String relation, String evidence) {
}
