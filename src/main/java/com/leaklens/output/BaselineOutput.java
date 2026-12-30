package com.leaklens.output;

import static com.leaklens.output.JsonOutput.object;

import java.util.Comparator;
import java.util.List;

import com.leaklens.model.Finding;
import com.leaklens.project.Baseline;

/** Writes the baseline of a project. It has no lines or scores, so it seldom has to change. */
public final class BaselineOutput {

    private BaselineOutput() {
    }

    public static String write(List<Finding> findings) {
        return Json.write(object("version", Baseline.VERSION, "findings", findings.stream()
                .sorted(Comparator.comparing(Finding::getRelativePath)
                        .thenComparing(finding -> finding.getPlace().id()))
                .map(finding -> object("id", finding.getPlace().id(),
                        "rule", finding.getPlace().ruleId(),
                        "path", finding.getRelativePath())).toList()));
    }
}
