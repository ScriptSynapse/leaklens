package com.leaklens.controller;

/** A page shown in the main area of the window. */
interface Screen {

    /** Called every time the page is opened, so that it shows the latest data. */
    void refresh();
}
