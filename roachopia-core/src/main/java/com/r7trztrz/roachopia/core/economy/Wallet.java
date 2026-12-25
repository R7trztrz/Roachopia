package com.r7trztrz.roachopia.core.economy;

/**
 * Session balance, independent of desktop resets and tool selection.
 *
 * @author Simon Tian
 */
public final class Wallet {
    private long balance;

    public long balance() {
        return balance;
    }

    void reset() {
        balance = 0;
    }

    void credit(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Negative sale proceeds");
        }
        balance = Math.addExact(balance, amount);
    }
}
