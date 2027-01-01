package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.LoginIdentity;
import com.r7trztrz.roachopia.core.live.auth.LoginListener;

import java.net.URI;
import java.util.UUID;
import java.util.concurrent.Future;

/**
 * Owns the verified account until logout or explicit invalidation. No QR state survives handoff.
 *
 * @author Simon Tian
 */
final class LoginSession implements AutoCloseable {
    final UUID id;
    final LoginCredentials credentials;
    final LoginListener listener;
    LoginIdentity identity;
    volatile byte[] avatar;
    volatile long avatarVersion;
    URI loadedAvatar;
    SessionMonitor monitor;
    Future<?> profileWork;
    long revision;

    LoginSession(UUID id, LoginCredentials credentials, LoginListener listener, LoginIdentity identity) {
        this.id = id;
        this.credentials = credentials;
        this.listener = listener;
        this.identity = identity;
    }

    void stopProfile() {
        revision++;
        if (profileWork != null) profileWork.cancel(true);
        profileWork = null;
    }

    @Override public void close() {
        if (monitor != null) monitor.close();
        stopProfile();
        credentials.close();
        avatar = null;
        loadedAvatar = null;
    }
}
