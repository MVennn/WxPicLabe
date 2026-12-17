package io.github.MVennn.WxPicLabel.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class DeferredSendGateTest {
    @Test public void alreadyObservedSuccessReturnsImmediately() {
        AtomicInteger sent = new AtomicInteger(3);
        assertTrue(DeferredSendGate.await(sent, new Object(), 2, 1000L));
    }

    @Test public void waitsForFreshSuccessThenReturnsTrue() throws Exception {
        AtomicInteger sent = new AtomicInteger(5);
        Object signal = new Object();
        CountDownLatch inWait = new CountDownLatch(1);
        Thread sender = new Thread(() -> {
            inWait.countDown();
            try { Thread.sleep(40L); } catch (InterruptedException ignored) { }
            sent.incrementAndGet();
            synchronized (signal) { signal.notifyAll(); }
        });
        sender.start();
        assertTrue(inWait.await(1, TimeUnit.SECONDS));
        assertTrue(DeferredSendGate.await(sent, signal, 5, 2000L));
        sender.join(1000L);
        assertFalse(sender.isAlive());
    }

    @Test public void oldSuccessAtBaseDoesNotConfirm() {
        AtomicInteger sent = new AtomicInteger(7);
        assertFalse(DeferredSendGate.await(sent, new Object(), 7, 30L));
    }

    @Test public void timeoutIsNeverSuccess() {
        AtomicInteger sent = new AtomicInteger(0);
        assertFalse(DeferredSendGate.await(sent, new Object(), 0, 30L));
    }

    @Test public void interruptIsFailureAndPreservesFlag() throws Exception {
        Object signal = new Object();
        AtomicInteger sent = new AtomicInteger(0);
        AtomicBoolean result = new AtomicBoolean(true);
        Thread waiter = new Thread(() -> result.set(DeferredSendGate.await(sent, signal, 0, 5000L)));
        waiter.start();
        Thread.sleep(40L);
        waiter.interrupt();
        waiter.join(1000L);
        assertFalse(waiter.isAlive());
        assertFalse(result.get());
        assertTrue(waiter.isInterrupted());
    }
}
