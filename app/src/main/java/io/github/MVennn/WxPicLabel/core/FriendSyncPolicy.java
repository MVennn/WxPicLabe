package io.github.MVennn.WxPicLabel.core;

/** 好友名单的后台刷新节奏。与 Android/Xposed API 无关，单测直接覆盖边界。 */
public final class FriendSyncPolicy {
    public static final long INITIAL_RETRY_MS = 1_500L;
    public static final long MAX_RETRY_MS = 30_000L;

    private FriendSyncPolicy() {}

    /** 第 n 次连续失败（从 0 计）后的等待：1.5s、3s、4.5s…，封顶 30s。 */
    public static long retryDelayMillis(int failures) {
        long n = Math.max(0, failures);
        return Math.min(MAX_RETRY_MS, INITIAL_RETRY_MS * (n + 1L));
    }
}