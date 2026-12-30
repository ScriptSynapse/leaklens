package com.leaklens.detection;

/** A rule of the scanned project was stopped, because it needs too much time or memory. */
public class CustomRuleException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    CustomRuleException(String message) {
        super(message);
    }
}
