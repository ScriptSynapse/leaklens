package com.leaklens.exception;

/**
 * The scan history exists, but trying again will not help, because a file is damaged or missing.
 * The user can put back a copy, or start a new history and keep the old files.
 */
public class HistoryUnusableException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public HistoryUnusableException(String message) {
        super(message);
    }

    public HistoryUnusableException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String suggestion() {
        return "If you have a backup of the folder, close LEAKLENS and put leaklens.db and "
                + "fingerprint.key back together. Otherwise you can start a new history. The old "
                + "files are then kept in a folder of their own.";
    }
}
