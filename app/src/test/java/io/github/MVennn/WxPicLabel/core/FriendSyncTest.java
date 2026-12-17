package io.github.MVennn.WxPicLabel.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FriendSyncTest {
    @Test
    public void firstStartWinsAndIdleFinishDoesNotRequestRerun() {
        FriendSyncGate gate = new FriendSyncGate();
        assertTrue(gate.tryStart());
        assertFalse(gate.finish());
    }

    @Test
    public void manyRequestsWhileRunningCoalesceIntoOneRerun() {
        FriendSyncGate gate = new FriendSyncGate();
        assertTrue(gate.tryStart());
        // 同步在途时连续来几个刷新令牌/启动探针，只能记一次补跑。
        assertFalse(gate.tryStart());
        assertFalse(gate.tryStart());
        assertFalse(gate.tryStart());
        assertTrue(gate.finish());
        assertFalse(gate.finish());
        // 补跑可以正常启动，且不会凭空再排下一轮。
        assertTrue(gate.tryStart());
        assertFalse(gate.finish());
    }

    @Test
    public void retryStartsQuicklyAndIsCapped() {
        assertEquals(1_500L, FriendSyncPolicy.retryDelayMillis(0));
        assertEquals(3_000L, FriendSyncPolicy.retryDelayMillis(1));
        assertEquals(30_000L, FriendSyncPolicy.retryDelayMillis(19));
        assertEquals(30_000L, FriendSyncPolicy.retryDelayMillis(20));
        assertEquals(30_000L, FriendSyncPolicy.retryDelayMillis(Integer.MAX_VALUE));
        assertEquals(1_500L, FriendSyncPolicy.retryDelayMillis(-1));
    }
}