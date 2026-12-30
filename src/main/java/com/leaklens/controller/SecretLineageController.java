package com.leaklens.controller;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.leaklens.model.CaseFile;
import com.leaklens.model.ExposureCase;
import com.leaklens.model.LineageGraph;
import com.leaklens.model.LineageNode;
import com.leaklens.service.SecretLineageService;
import com.leaklens.util.Formats;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;

/** Shows what one credential is connected with. */
class SecretLineageController extends ForensicsScreen {

    private static final int FEW = 12;
    private static final int MANY = 100;

    private final SecretLineageService lineage = new SecretLineageService();
    private final LineageView view = new LineageView(this::choose);
    private CaseFile shown;
    private LineageGraph graph;
    private LineageNode chosen;

    @FXML
    private ScrollPane graphPane;
    @FXML
    private Label omittedLabel;
    @FXML
    private CheckBox allBox;
    @FXML
    private Label nodeLabel;
    @FXML
    private Label nodeDetail;
    @FXML
    private Label linksLabel;
    @FXML
    private Button openButton;

    SecretLineageController(ForensicsContext context, Navigator navigator) {
        super(context, navigator, true);
    }

    @Override
    void setUp() {
        graphPane.setContent(view);
        Views.collapseWhenHidden(openButton);
        allBox.selectedProperty().addListener(observable -> {
            if (shown != null) {
                draw();
            }
        });
    }

    @Override
    void show(CaseFile file) {
        boolean same = shown != null
                && shown.exposureCase().id() == file.exposureCase().id()
                && shown.timeline().equals(file.timeline());
        shown = file;
        if (!same) {
            chosen = null;
            draw();
        }
    }

    private void draw() {
        graph = lineage.trace(shown.evidence().orElseThrow().investigation(),
                shown.timeline().orElseThrow(), allBox.isSelected() ? MANY : FEW);
        view.show(graph);
        omittedLabel.setText(graph.omitted().isEmpty() ? "Everything the investigation found"
                : graph.omitted().entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .map(entry -> entry.getKey().title() + ": "
                                + Formats.number(entry.getValue()))
                        .collect(Collectors.joining(", ", "Not shown: ", "")));
        allBox.setVisible(allBox.isSelected() || !graph.omitted().isEmpty());
        // The choice may have been left out of the smaller graph.
        String start = "credential:" + shown.exposureCase().fingerprint();
        choose(graph.nodes().stream().filter(node -> node.equals(chosen)).findFirst()
                .orElseGet(() -> graph.nodes().stream().filter(node -> node.id().equals(start))
                        .findFirst().orElseThrow()));
    }

    private void choose(LineageNode node) {
        chosen = node;
        view.choose(node);
        nodeLabel.setText(node.label());
        nodeDetail.setText(node.detail());
        Map<String, String> names = graph.nodes().stream()
                .collect(Collectors.toMap(LineageNode::id, LineageNode::label));
        linksLabel.setText(graph.links().stream()
                .filter(link -> link.from().equals(node.id()) || link.to().equals(node.id()))
                .map(link -> names.get(link.from()) + " \u2192 " + names.get(link.to()) + "\n    "
                        + link.relation() + " (" + link.evidence() + ")")
                .collect(Collectors.joining("\n")));
        openButton.setVisible(findOtherCase(node).isPresent());
    }

    @FXML
    private void openOther() {
        findOtherCase(chosen).ifPresent(item -> context().chooseCase(item.id()));
    }

    /** Finds the case of another credential in the graph. */
    private Optional<ExposureCase> findOtherCase(LineageNode node) {
        return node.id().equals("credential:" + shown.exposureCase().fingerprint())
                ? Optional.empty()
                : context().snapshot().exposures().stream()
                        .flatMap(exposures -> exposures.cases().stream())
                        .filter(item -> node.id().equals("credential:" + item.fingerprint()))
                        .findFirst();
    }
}
