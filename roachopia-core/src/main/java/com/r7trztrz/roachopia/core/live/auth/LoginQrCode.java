package com.r7trztrz.roachopia.core.live.auth;

import java.util.Objects;

/**
 * Unscaled QR modules in row-major order. True denotes black. The renderer adds the
 * quiet zone and scales by whole pixels. Discard the matrix when the challenge ends.
 *
 * @author Simon Tian
 */
public final class LoginQrCode {
    private final int size;
    private final boolean[] modules;

    /** Standard QR versions 1 through 40 have 21 through 177 modules in steps of four. */
    public LoginQrCode(int size, boolean[] modules) {
        Objects.requireNonNull(modules, "modules");
        if (size < 21 || size > 177 || (size - 21) % 4 != 0 || modules.length != size * size) {
            throw new IllegalArgumentException("Invalid QR dimensions");
        }
        this.size = size;
        this.modules = modules.clone();
    }

    public int size() {
        return size;
    }

    public boolean isBlack(int x, int y) {
        Objects.checkIndex(x, size);
        Objects.checkIndex(y, size);
        return modules[y * size + x];
    }

    @Override
    public String toString() {
        return "LoginQrCode[redacted]";
    }
}
