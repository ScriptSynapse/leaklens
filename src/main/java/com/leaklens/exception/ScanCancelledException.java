package com.leaklens.exception;

/** The user stopped a scan before it finished. */
public class ScanCancelledException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public ScanCancelledException() {
        super("The scan was cancelled.");
    }

    @Override
    public String suggestion() {
        return "Start a new scan when you are ready.";
    }
}
