package com.r7trztrz.roachopia.bilibili.http;

import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

import static com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient.MAX_RESPONSE_BYTES;

/**
 * Checks declared and streamed sizes before forwarding buffers to the JDK collector.
 * The collector never receives a partial oversized chunk or an HTTP error body.
 *
 * @author Simon Tian
 */
final class LimitedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {
    private final HttpResponse.BodySubscriber<byte[]> collector = HttpResponse.BodySubscribers.ofByteArray();
    private final BilibiliApiException rejection;
    private Flow.Subscription subscription;
    private int remaining = MAX_RESPONSE_BYTES;
    private boolean done;

    LimitedBodySubscriber(HttpResponse.ResponseInfo info) {
        int status = info.statusCode();
        if (status != 200) {
            rejection = BilibiliApiException.response(status, classify(status));
        } else if (info.headers().firstValueAsLong("Content-Length").orElse(0) > MAX_RESPONSE_BYTES) {
            rejection = BilibiliApiException.response(status, Reason.PROTOCOL);
        } else {
            rejection = null;
        }
    }

    private static Reason classify(int status) {
        return switch (status) {
            case 401, 403 -> Reason.ACCESS_DENIED;
            case 408, 504 -> Reason.TIMEOUT;
            case 429 -> Reason.RATE_LIMITED;
            default -> status >= 500 && status < 600 ? Reason.NETWORK : Reason.PROTOCOL;
        };
    }

    @Override
    public CompletionStage<byte[]> getBody() {
        return rejection == null ? collector.getBody() : CompletableFuture.failedFuture(rejection);
    }

    @Override
    public void onSubscribe(Flow.Subscription subscription) {
        this.subscription = subscription;
        if (rejection != null) {
            // The collector never subscribed, so do not signal an error to it.
            done = true;
            subscription.cancel();
        } else {
            collector.onSubscribe(subscription);
        }
    }

    @Override
    public void onNext(List<ByteBuffer> buffers) {
        if (done) return;
        for (var buffer : buffers) {
            if (buffer.remaining() > remaining) {
                reject(BilibiliApiException.response(200, Reason.PROTOCOL));
                return;
            }
            remaining -= buffer.remaining();
        }
        collector.onNext(buffers);
    }

    private void reject(BilibiliApiException failure) {
        onError(failure);
        subscription.cancel();
    }

    @Override
    public void onError(Throwable failure) {
        if (done) return;
        done = true;
        collector.onError(failure);
    }

    @Override
    public void onComplete() {
        if (done) return;
        done = true;
        collector.onComplete();
    }
}
