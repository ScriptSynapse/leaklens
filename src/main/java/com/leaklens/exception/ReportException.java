package com.leaklens.exception;

/** A report cannot be created or saved. */
public class ReportException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public ReportException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String suggestion() {
        return "If the file is open in another program, close it there. Otherwise choose a "
                + "different folder.";
    }
}
