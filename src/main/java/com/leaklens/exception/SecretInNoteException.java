package com.leaklens.exception;

/** A note was not saved, because it seems to contain a credential. */
public class SecretInNoteException extends LeakLensException {

    private static final long serialVersionUID = 1L;

    public SecretInNoteException() {
        super("The note was not saved, because it seems to contain a credential.");
    }

    @Override
    public String suggestion() {
        return "Describe the credential instead, for example \"the old mail password\".";
    }
}
