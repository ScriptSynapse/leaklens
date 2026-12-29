package com.leaklens.exception;

/**
 * Base class for every failure LEAKLENS can explain to the user.
 *
 * <p>It is a checked exception, so the compiler forces callers to decide how to handle it.
 * Messages must never contain text read from a scanned file.
 */
public abstract class LeakLensException extends Exception {

    private static final long serialVersionUID = 1L;

    protected LeakLensException(String message) {
        super(message);
    }

    protected LeakLensException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Tells the user what they can do next. */
    public abstract String suggestion();
}
