package com.leaklens.controller;

/** Asks the user before something is lost. Tests answer without opening a dialog. */
interface Questions {

    /**
     * @param action what the confirming button does, such as "Delete scan"
     * @param cancel text of the button that changes nothing
     * @return true only if the user chose the confirming button
     */
    boolean confirm(String question, String explanation, String action, String cancel);
}
