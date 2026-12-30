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
        return "Check that the disk has free space and that no other program is using the key "
                + "file, then try again. Do not delete it, because earlier findings can only be "
                + "recognised with this key.";
    }
}
