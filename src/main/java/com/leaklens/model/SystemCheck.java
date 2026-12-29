package com.leaklens.model;

/**
 * Result of one start-up check.
 *
 * @param name   component that was checked
 * @param passed whether the component is usable
 * @param detail version number, or the reason for the failure
 */
public record SystemCheck(String name, boolean passed, String detail) {
}
