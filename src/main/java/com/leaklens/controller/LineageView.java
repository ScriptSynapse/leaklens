package com.leaklens.controller;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.leaklens.model.LineageGraph;
import com.leaklens.model.LineageLink;
import com.leaklens.model.LineageNode;
import com.leaklens.model.LineageNodeKind;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.shape.CubicCurve;

/**
 * Draws a lineage graph in four columns, so that links always lead from left to right. Choosing
 * a node highlights everything it is directly connected with.
 */
final class LineageView extends Pane {

    private static final double HEADER = 30;
    private static final double ROW = 42;
    private static final double NODE_HEIGHT = 32;
    private static final double GAP = 54;
    private static final double SMALLEST_NODE = 112;

    private final Map<LineageNodeKind, Label> headers = new EnumMap<>(LineageNodeKind.class);
    private final Map<LineageNodeKind, List<ToggleButton>> columns =
            new EnumMap<>(LineageNodeKind.class);
    private final Map<String, ToggleButton> buttons = new HashMap<>();
    private final Map<LineageLink, CubicCurve> curves = new LinkedHashMap<>();
    private final Consumer<LineageNode> onChoose;

    /** @param onChoose receives the node the user clicks */
    LineageView(Consumer<LineageNode> onChoose) {
        this.onChoose = onChoose;
        for (LineageNodeKind kind : LineageNodeKind.values()) {
            Label header = new Label(kind.title());
            header.getStyleClass().add("muted");
            headers.put(kind, header);
        }
    }

    void show(LineageGraph graph) {
        columns.clear();
        buttons.clear();
        curves.clear();
        ToggleGroup group = new ToggleGroup();
        Views.keepOneSelected(group);
        for (LineageNode node : graph.nodes()) {
            ToggleButton button = createNode(node);
            button.setToggleGroup(group);
            columns.computeIfAbsent(node.kind(), kind -> new ArrayList<>()).add(button);
            buttons.put(node.id(), button);
        }
        for (LineageLink link : graph.links()) {
            CubicCurve curve = new CubicCurve();
            curve.getStyleClass().add("lineage-link");
            curves.put(link, curve);
        }
        // The links come first, so that nodes are drawn on top of them.
        getChildren().setAll(curves.values());
        getChildren().addAll(headers.values());
        columns.values().forEach(getChildren()::addAll);
    }

    /** Highlights a node and its links. */
    void choose(LineageNode node) {
        buttons.get(node.id()).setSelected(true);
        Set<String> connected = new HashSet<>(Set.of(node.id()));
        curves.forEach((link, curve) -> {
            boolean near = link.from().equals(node.id()) || link.to().equals(node.id());
            setStyle(curve, "lineage-link-on", near);
            if (near) {
                connected.add(link.from());
                connected.add(link.to());
                curve.toFront();
            }
        });
        buttons.forEach((id, button) -> {
            setStyle(button, "lineage-far", !connected.contains(id));
            button.toFront();
        });
    }

    private ToggleButton createNode(LineageNode node) {
        ToggleButton button = new ToggleButton(node.label());
        button.getStyleClass().add("lineage-node");
        button.setTooltip(new Tooltip(node.label() + "\n" + node.detail()));
        // The file name at the end of a long path matters most.
        button.setTextOverrun(node.kind() == LineageNodeKind.FILE
                ? OverrunStyle.LEADING_ELLIPSIS : OverrunStyle.ELLIPSIS);
        if (node.kind() != LineageNodeKind.COMMIT) {
            Region dot = new Region();
            dot.getStyleClass().addAll("dot",
                    node.active() ? "severity-critical" : "severity-informational");
            button.setGraphic(dot);
        }
        button.setOnAction(event -> onChoose.accept(node));
        return button;
    }

    private static void setStyle(Node node, String style, boolean on) {
        node.getStyleClass().remove(style);
        if (on) {
            node.getStyleClass().add(style);
        }
    }

    private int rows() {
        return columns.values().stream().mapToInt(List::size).max().orElse(1);
    }

    @Override
    protected double computeMinWidth(double height) {
        return 4 * SMALLEST_NODE + 3 * GAP;
    }

    @Override
    protected double computePrefWidth(double height) {
        return computeMinWidth(height);
    }

    @Override
    protected double computePrefHeight(double width) {
        return HEADER + rows() * ROW;
    }

    @Override
    protected void layoutChildren() {
        double nodeWidth = Math.max(SMALLEST_NODE, (getWidth() - 3 * GAP) / 4);
        double height = Math.max(getHeight() - HEADER, rows() * ROW);
        for (LineageNodeKind kind : LineageNodeKind.values()) {
            double x = kind.ordinal() * (nodeWidth + GAP);
            headers.get(kind).resizeRelocate(x, 0, nodeWidth, HEADER - 6);
            List<ToggleButton> nodes = columns.getOrDefault(kind, List.of());
            double y = HEADER + (Math.min(height, rows() * ROW) - nodes.size() * ROW) / 2;
            for (ToggleButton button : nodes) {
                button.resizeRelocate(x, y, nodeWidth, NODE_HEIGHT);
                y += ROW;
            }
        }
        curves.forEach((link, curve) -> {
            Region from = buttons.get(link.from());
            Region to = buttons.get(link.to());
            double startX = from.getLayoutX() + nodeWidth;
            double startY = from.getLayoutY() + NODE_HEIGHT / 2;
            double endY = to.getLayoutY() + NODE_HEIGHT / 2;
            double bend = (to.getLayoutX() - startX) / 2;
            curve.setStartX(startX);
            curve.setStartY(startY);
            curve.setControlX1(startX + bend);
            curve.setControlY1(startY);
            curve.setControlX2(to.getLayoutX() - bend);
            curve.setControlY2(endY);
            curve.setEndX(to.getLayoutX());
            curve.setEndY(endY);
        });
    }
}
