package com.leaklens.config;

/**
 * Where the main window was when LEAKLENS closed.
 *
 * @param x         left edge, when not maximised
 * @param y         top edge, when not maximised
 * @param width     width, when not maximised
 * @param height    height, when not maximised
 * @param maximized whether the window filled the screen
 */
public record WindowState(double x, double y, double width, double height, boolean maximized) {

    public WindowState {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(width)
                || !Double.isFinite(height) || width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Not a possible window position");
        }
    }
}
