package com.r7trztrz.roachopia.bilibili.auth.qr;

/**
 * Provider replies, independent of local task state and account verification.
 *
 * @author Simon Tian
 */
public enum QrPollStatus {
    WAITING, SCANNED, CONFIRMED, EXPIRED, UNKNOWN
}
