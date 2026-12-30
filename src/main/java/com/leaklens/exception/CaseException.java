package com.leaklens.exception;

/** A step that a case does not allow at this moment. */
public class CaseException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    private final String suggestion;

    public CaseException(String message, String suggestion) {
        super(message);
        this.suggestion = suggestion;
    }

    @Override
    public String suggestion() {
        return suggestion;
    }
}
