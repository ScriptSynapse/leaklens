package com.leaklens.exception;

/** A scan started but could not be completed. */
public class ScanFailedException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    private final String suggestion;

    public ScanFailedException(String message, Throwable cause) {
        this(message, "Check that the folder is still available, then run the scan again.", cause);
    }

    public ScanFailedException(String message, String suggestion, Throwable cause) {
        super(message, cause);
        this.suggestion = suggestion;
    }

    @Override
    public String suggestion() {
        return suggestion;
    }
}
