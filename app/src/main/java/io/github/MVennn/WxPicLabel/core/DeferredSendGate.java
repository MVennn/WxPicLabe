package io.github.MVennn.WxPicLabel.core;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 等待一次新的图片发送成功事件。超时或线程被中断都返回 false，不能当成功。
 */
public final class DeferredSendGate {
    private DeferredSendGate() { }

    public static boolean await(AtomicInteger sent, Object signal, int base, long timeoutMs) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(0L, timeoutMs));
        synchronized (signal) {
            while (sent.get() <= base) {
                long remainNanos = deadline - System.nanoTime();
                if (remainNanos <= 0L) {
                    return false;
                }
                try {
                    TimeUnit.NANOSECONDS.timedWait(signal, remainNanos);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return true;
    }
}
