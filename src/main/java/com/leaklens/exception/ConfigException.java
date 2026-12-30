package com.leaklens.exception;

/**
 * The configuration of a project cannot be used. The message says where the mistake is, but never
 * quotes the file, because that could contain a credential too.
 */
public class ConfigException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    private final String suggestion;

    public ConfigException(String message, String suggestion) {
        super(message);
        this.suggestion = suggestion;
    }

    @Override
    public String suggestion() {
        return suggestion;
    }
}
