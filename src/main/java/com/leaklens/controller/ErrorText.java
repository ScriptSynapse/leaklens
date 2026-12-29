package com.leaklens.controller;

import com.leaklens.exception.LeakLensException;

/** Explains a failure in words that are safe and useful to show. */
final class ErrorText {

    private ErrorText() {
    }

    static String describe(Throwable failure) {
        if (failure instanceof LeakLensException expected) {
            return expected.getMessage() + "\n" + expected.suggestion();
        }
        // The details of an unknown error could include text from a scanned file.
        return "Something unexpected went wrong. Try again, or restart LEAKLENS.";
    }
}
