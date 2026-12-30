package com.leaklens.controller;

import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.ScanFailedException;

/** Explains a failure in words that are safe and useful to show. */
final class ErrorText {

    private ErrorText() {
    }

    /** Whether a failure is a defect in LEAKLENS, and not something the user can correct. */
    static boolean isUnexpected(Throwable failure) {
        return failure instanceof RuntimeException || failure instanceof Error
                || (failure instanceof ScanFailedException
                || failure instanceof GitHistoryException) && isUnexpected(failure.getCause());
    }

    static String describe(Throwable failure) {
        if (failure instanceof LeakLensException expected) {
            return expected.getMessage() + "\n" + expected.suggestion();
        }
        // The details of an unknown error could include text from a scanned file.
        return "Something unexpected went wrong. Try again, or restart LEAKLENS.";
    }
}
