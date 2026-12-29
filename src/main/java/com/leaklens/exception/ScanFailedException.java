package com.leaklens.exception;

/** A scan started but could not be completed. */
public class ScanFailedException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public ScanFailedException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String suggestion() {
        return "Check that the folder is still available, then run the scan again.";
    }
}
