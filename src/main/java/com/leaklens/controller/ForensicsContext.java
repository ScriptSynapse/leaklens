package com.leaklens.controller;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.leaklens.exception.DatabaseException;
import com.leaklens.model.BlastRadius;
import com.leaklens.model.CaseFile;
import com.leaklens.model.ExposureCase;
import com.leaklens.model.ProjectExposures;
import com.leaklens.model.SavedProject;
import com.leaklens.service.ExposureCaseService;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/**
 * The project and credential that all forensic screens show, so the user chooses them only once.
 */
class ForensicsContext {

    /**
     * Everything the screens need, loaded together so that they never disagree.
     *
     * @param projects  all projects that were investigated
     * @param exposures the chosen project
     * @param file      the chosen case of that project
     */
    record Snapshot(List<SavedProject> projects, Optional<ProjectExposures> exposures,
            Optional<CaseFile> file) {
    }

    private final ExposureCaseService cases;
    private final Background background;
    private final ReadOnlyObjectWrapper<Snapshot> snapshot = new ReadOnlyObjectWrapper<>(
            new Snapshot(List.of(), Optional.empty(), Optional.empty()));
    private final ReadOnlyStringWrapper problem = new ReadOnlyStringWrapper("");
    private Long projectId;
    private Long caseId;
    private int newestRequest;

    ForensicsContext(ExposureCaseService cases, Background background) {
        this.cases = cases;
        this.background = background;
    }

    ReadOnlyObjectProperty<Snapshot> snapshotProperty() {
        return snapshot.getReadOnlyProperty();
    }

    Snapshot snapshot() {
        return snapshot.get();
    }

    /** Explains why the data could not be loaded, or is empty. */
    ReadOnlyStringProperty problemProperty() {
        return problem.getReadOnlyProperty();
    }

    void chooseProject(long id) {
        if (projectId == null || projectId != id) {
            projectId = id;
            caseId = null;
            refresh();
        }
    }

    void chooseCase(long id) {
        if (caseId == null || caseId != id) {
            caseId = id;
            refresh();
        }
    }

    /** Shows the project in a folder after it was investigated. */
    void showProject(Path folder) {
        background.run(cases::findInvestigatedProjects, projects -> {
            projects.stream().filter(item -> item.project().rootDirectory().equals(folder))
                    .findFirst().ifPresent(item -> {
                        if (projectId == null || projectId != item.id()) {
                            projectId = item.id();
                            caseId = null;
                        }
                    });
            refresh();
        }, failure -> problem.set(ErrorText.describe(failure)));
    }

    /** Loads the data again, and keeps the choices if they still exist. */
    void refresh() {
        Long project = projectId;
        Long item = caseId;
        int request = ++newestRequest;
        background.run(() -> load(project, item), loaded -> {
            if (request != newestRequest) {
                return; // The user has chosen something else in the meantime.
            }
            problem.set("");
            projectId = loaded.exposures().map(found -> found.project().id()).orElse(null);
            caseId = loaded.file().map(found -> found.exposureCase().id()).orElse(null);
            snapshot.set(loaded);
        }, failure -> problem.set(ErrorText.describe(failure)));
    }

    private Snapshot load(Long project, Long item) throws DatabaseException {
        List<SavedProject> projects = cases.findInvestigatedProjects();
        Optional<SavedProject> chosen = projects.stream()
                .filter(candidate -> project != null && candidate.id() == project).findFirst()
                .or(() -> projects.stream().findFirst());
        Optional<ProjectExposures> exposures = chosen.isEmpty() ? Optional.empty()
                : cases.findExposures(chosen.get().id());
        List<ExposureCase> available = exposures.map(ProjectExposures::cases).orElse(List.of());
        Optional<ExposureCase> selected = available.stream()
                .filter(candidate -> item != null && candidate.id() == item).findFirst()
                .or(() -> available.stream().filter(candidate -> candidate.progress().isOpen())
                        .max(Comparator.comparingInt(candidate -> spread(exposures, candidate))))
                .or(() -> available.stream().findFirst());
        Optional<CaseFile> file = selected.isEmpty() ? Optional.empty()
                : cases.findCase(selected.get().id());
        return new Snapshot(projects, exposures, file);
    }

    /** Without a choice, the credential that spread the most needs attention first. */
    private static int spread(Optional<ProjectExposures> exposures, ExposureCase item) {
        return exposures.map(found -> found.radii().get(item.id())).map(BlastRadius::score)
                .orElse(-1);
    }
}
