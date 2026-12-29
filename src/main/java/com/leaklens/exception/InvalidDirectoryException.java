package com.leaklens.exception;

/** The selected directory cannot be scanned. */
public class InvalidDirectoryException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public InvalidDirectoryException(String message) {
        super(message);
    }

    public InvalidDirectoryException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String suggestion() {
        return "Choose an existing folder that you have permission to read.";
    }
}
