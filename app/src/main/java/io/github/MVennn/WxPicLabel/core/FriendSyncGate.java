package io.github.MVennn.WxPicLabel.core;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 好友同步单飞闸：同一时刻只跑一轮；在途时来的请求只记账，本轮结束补跑一次。
 * 纯 JVM 逻辑，便于单测并发合并行为。
 */
public final class FriendSyncGate {
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean rerun = new AtomicBoolean(false);

    /** 抢到执行权返回 true；已有线程在跑则记下补跑并返回 false。 */
    public boolean tryStart() {
        if (running.compareAndSet(false, true)) {
            return true;
        }
        rerun.set(true);
        return false;
    }

    /** 本轮结束释放执行权；返回 true 表示期间有排队请求，需要立刻再跑一轮。 */
    public boolean finish() {
        running.set(false);
        return rerun.getAndSet(false);
    }
}