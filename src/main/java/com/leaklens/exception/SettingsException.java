package com.leaklens.exception;

/** A setting is not valid, or the settings cannot be saved. */
public class SettingsException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    private final String suggestion;

    public SettingsException(String message, String suggestion) {
        super(message);
        this.suggestion = suggestion;
    }

    public SettingsException(String message, String suggestion, Throwable cause) {
        super(message, cause);
        this.suggestion = suggestion;
    }

    @Override
    public String suggestion() {
        return suggestion;
    }
}
