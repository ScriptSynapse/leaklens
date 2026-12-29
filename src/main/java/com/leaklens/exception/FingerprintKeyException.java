package com.leaklens.exception;

/** The secret key used to fingerprint findings cannot be loaded or created. */
public class FingerprintKeyException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public FingerprintKeyException(String message) {
        super(message);
    }

    public FingerprintKeyException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public String suggestion() {
        return "Check that the key file is readable. Deleting it creates a new key, but earlier "
                + "findings will then no longer be recognised.";
    }
}
