package com.leaklens.detection;

/**
 * A named value found in a file, such as {@code timeout = "30"}.
 *
 * @param name  variable, key, element or attribute name
 * @param value text assigned to it, without quotes
 * @param start position of the value in the text
 */
record Assignment(String name, String value, int start) {

    int end() {
        return start + value.length();
    }

    @Override
    public String toString() {
        return "Assignment[start=" + start + ", value=<hidden>]";
    }
}
