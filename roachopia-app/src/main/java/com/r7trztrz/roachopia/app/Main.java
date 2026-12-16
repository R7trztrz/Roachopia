package com.r7trztrz.roachopia.app;

import com.r7trztrz.roachopia.desktop.RoachopiaApplication;

/**
 * Starts Roachopia through a plain Java entry point for IDE and Maven launches.
 *
 * @author Simon Tian
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        RoachopiaApplication.launchDesktop(args);
    }
}
