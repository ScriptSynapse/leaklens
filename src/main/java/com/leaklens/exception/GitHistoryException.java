package com.leaklens.exception;

/** The history of a repository cannot be read, or cannot be read safely. */
public class GitHistoryException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    private final String suggestion;

    public GitHistoryException(String message, String suggestion) {
        this(message, suggestion, null);
    }

    public GitHistoryException(String message, String suggestion, Throwable cause) {
        super(message, cause);
        this.suggestion = suggestion;
    }

    @Override
    public String suggestion() {
        return suggestion;
    }
}
