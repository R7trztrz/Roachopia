package com.r7trztrz.roachopia.tools.preview;

import javafx.application.Application;

/**
 * Starts the standalone preview from Maven or an IDE.
 *
 * @author Simon Tian
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        Application.launch(PreviewApplication.class, args);
    }
}
