package com.leaklens;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.leaklens.config.WindowState;

import javafx.geometry.Rectangle2D;

class WindowMemoryTest {

    private static final Rectangle2D LAPTOP = new Rectangle2D(0, 0, 1536, 824);
    private static final Rectangle2D MONITOR_ON_THE_LEFT = new Rectangle2D(-1920, 0, 1920, 1040);

    @Test
    void reopensAWindowOnAnyConnectedScreen() {
        assertTrue(isReachable(100, 50, LAPTOP));
        assertTrue(isReachable(-1700, 50, LAPTOP, MONITOR_ON_THE_LEFT));
    }

    @Test
    void doesNotReopenAWindowOutOfReach() {
        assertFalse(isReachable(-1700, 50, LAPTOP), "its monitor was disconnected");
        assertFalse(isReachable(100, -200, LAPTOP), "the title bar is above the screen");
        assertFalse(isReachable(-32000, -32000, LAPTOP), "Windows puts minimised windows here");
        assertFalse(WindowMemory.isReachable(new WindowState(0, 0, 2400, 700, false),
                List.of(LAPTOP)), "it is wider than the screen");
    }

    private static boolean isReachable(double x, double y, Rectangle2D... screens) {
        return WindowMemory.isReachable(new WindowState(x, y, 1240, 780, false), List.of(screens));
    }
}
