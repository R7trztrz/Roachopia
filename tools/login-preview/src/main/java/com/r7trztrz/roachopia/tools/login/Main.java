package com.r7trztrz.roachopia.tools.login;

import javafx.application.Application;

/**
 * Non-modular launcher for the opt-in Maven tool.
 *
 * @author Simon Tian
 */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        Application.launch(LoginPreview.class, args);
    }
}
