package com.leaklens.controller;

/**
 * An option in a drop-down list.
 *
 * @param label text shown to the user
 * @param value what the option stands for, or null for an option such as "All severities"
 */
record Choice<T>(String label, T value) {

    /** JavaFX shows this text in the list. */
    @Override
    public String toString() {
        return label;
    }
}
