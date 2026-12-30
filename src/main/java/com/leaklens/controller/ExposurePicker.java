package com.leaklens.controller;

import java.util.List;

import com.leaklens.model.ExposureCase;
import com.leaklens.model.ProjectExposures;

import javafx.scene.control.ComboBox;
import javafx.scene.layout.HBox;

/** Drop-down lists for the project and credential that all forensic screens share. */
final class ExposurePicker extends HBox {

    private final ForensicsContext context;
    private final ComboBox<Choice<Long>> project = new ComboBox<>();
    private final ComboBox<Choice<Long>> credential = new ComboBox<>();
    /** Filling a list looks like a choice of the user, so choices are ignored meanwhile. */
    private boolean updating;

    /** @param withCredential whether to offer the credentials of the project as well */
    ExposurePicker(ForensicsContext context, boolean withCredential) {
        this.context = context;
        getStyleClass().add("screen-header");
        project.setId("projectChoice");
        project.setAccessibleText("Project");
        project.setPrefWidth(220);
        project.setMinWidth(150);
        credential.setId("credentialChoice");
        credential.setAccessibleText("Credential");
        credential.setPrefWidth(460);
        getChildren().add(project);
        if (withCredential) {
            getChildren().add(credential);
        }
        project.valueProperty().addListener((observable, before, chosen) -> {
            if (!updating && chosen != null) {
                context.chooseProject(chosen.value());
            }
        });
        credential.valueProperty().addListener((observable, before, chosen) -> {
            if (!updating && chosen != null) {
                context.chooseCase(chosen.value());
            }
        });
        context.snapshotProperty().addListener(observable -> update());
        update();
    }

    private void update() {
        ForensicsContext.Snapshot snapshot = context.snapshot();
        updating = true;
        fill(project, snapshot.projects().stream()
                .map(item -> new Choice<>(item.project().name(), item.id())).toList(),
                snapshot.exposures().map(item -> item.project().id()).orElse(null));
        fill(credential, snapshot.exposures().map(ProjectExposures::cases).orElse(List.of())
                .stream().map(item -> new Choice<>(describe(item), item.id())).toList(),
                snapshot.file().map(item -> item.exposureCase().id()).orElse(null));
        updating = false;
        setVisible(!snapshot.projects().isEmpty());
    }

    private static void fill(ComboBox<Choice<Long>> box, List<Choice<Long>> choices, Long chosen) {
        if (!box.getItems().equals(choices)) {
            box.getItems().setAll(choices);
        }
        box.setValue(choices.stream().filter(choice -> choice.value().equals(chosen))
                .findFirst().orElse(null));
    }

    private static String describe(ExposureCase item) {
        return item.number() + ", " + item.type().displayName() + " "
                + item.fingerprint().substring(0, 8) + ": " + item.progress().describe();
    }
}
