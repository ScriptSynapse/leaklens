package com.leaklens.controller;

import java.util.List;
import java.util.Objects;

import com.leaklens.config.Theme;

import javafx.scene.Scene;

/** Applies the stylesheets of a theme. */
public final class Appearance {

    private static final String BASE = stylesheet("leaklens");
    private static final String LIGHT = stylesheet("light");

    private Appearance() {
    }

    public static void apply(Scene scene, Theme theme) {
        scene.getStylesheets().setAll(stylesheets(theme));
    }

    static List<String> stylesheets(Theme theme) {
        return theme == Theme.LIGHT ? List.of(BASE, LIGHT) : List.of(BASE);
    }

    private static String stylesheet(String name) {
        String path = "/css/" + name + ".css";
        return Objects.requireNonNull(Appearance.class.getResource(path),
                () -> "Missing application resource: " + path).toExternalForm();
    }
}
