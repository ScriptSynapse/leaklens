package com.leaklens.output;

import com.leaklens.model.Severity;
import com.leaklens.project.CheckReport;

/** Turns a report into text. The same report always gives the same text. */
public enum OutputFormat {

    /** For people. */
    TEXT {
        @Override
        public String write(CheckReport report, Severity failOn) {
            return new TextOutput(report, failOn).write();
        }
    },
    /** For scripts, as described by docs/schema/leaklens-report-1.schema.json. */
    JSON {
        @Override
        public String write(CheckReport report, Severity failOn) {
            return Json.write(new JsonOutput(report, failOn).create());
        }
    },
    /** For code scanning tools. */
    SARIF {
        @Override
        public String write(CheckReport report, Severity failOn) {
            return Json.write(new SarifOutput(report).create());
        }
    };

    /** @param failOn least severe finding that makes the check fail */
    public abstract String write(CheckReport report, Severity failOn);
}
