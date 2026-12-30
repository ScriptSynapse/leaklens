package com.leaklens;

import java.util.List;
import java.util.Optional;

import com.leaklens.config.WindowState;
import com.leaklens.config.WindowStateStore;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

/** Opens the window where it was the last time. */
final class WindowMemory {

    /** Enough of the title bar to drag the window with the mouse. */
    private static final int TITLE_BAR = 30;

    private final Stage stage;
    private final WindowStateStore store;
    /** The last position that was neither maximised nor minimised. */
    private WindowState normal;

    WindowMemory(Stage stage, WindowStateStore store) {
        this.stage = stage;
        this.store = store;
    }

    /** Must be called before the window is shown. */
    void restore() {
        Optional<WindowState> saved = store.load().filter(state -> isReachable(state,
                Screen.getScreens().stream().map(Screen::getVisualBounds).toList()));
        if (saved.isPresent()) {
            WindowState state = saved.get();
            normal = state;
            stage.setX(state.x());
            stage.setY(state.y());
            stage.setWidth(state.width());
            stage.setHeight(state.height());
            stage.setMaximized(state.maximized());
        } else {
            // On a small or magnified laptop screen, the preferred size would not fit.
            Rectangle2D screen = Screen.getPrimary().getVisualBounds();
            stage.setMaximized(screen.getWidth() < 1240 || screen.getHeight() < 830);
        }
        // Windows may move the window before JavaFX hears that it was maximised, so the check
        // happens a moment later.
        InvalidationListener listener = observable -> Platform.runLater(this::remember);
        for (ObservableValue<?> value : List.of(stage.xProperty(), stage.yProperty(),
                stage.widthProperty(), stage.heightProperty())) {
            value.addListener(listener);
        }
    }

    void save() {
        if (normal != null) {
            store.save(new WindowState(normal.x(), normal.y(), normal.width(), normal.height(),
                    stage.isMaximized()));
        }
    }

    /** False if the window would open out of reach, for example on a monitor that is gone. */
    static boolean isReachable(WindowState state, List<Rectangle2D> screens) {
        double middle = state.x() + state.width() / 2;
        return screens.stream().anyMatch(screen -> screen.contains(middle, state.y() + TITLE_BAR / 2.0)
                && state.width() <= screen.getWidth() + TITLE_BAR
                && state.height() <= screen.getHeight() + TITLE_BAR);
    }

    private void remember() {
        if (stage.isShowing() && !stage.isMaximized() && !stage.isIconified()) {
            normal = new WindowState(stage.getX(), stage.getY(), stage.getWidth(),
                    stage.getHeight(), false);
        }
    }
}
