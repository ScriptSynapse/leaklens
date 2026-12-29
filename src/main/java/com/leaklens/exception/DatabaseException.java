package com.leaklens.exception;

/** The local database cannot be opened, read or changed. */
public class DatabaseException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public DatabaseException(String message) {
        super(message);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String suggestion() {
        return "Check that the disk has free space and that no other program is using the "
                + "database file, then try again.";
    }
}
