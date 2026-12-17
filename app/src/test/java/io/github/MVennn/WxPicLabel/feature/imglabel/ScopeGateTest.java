package io.github.MVennn.WxPicLabel.feature.imglabel;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class ScopeGateTest {
    private static Set<String> ids(String... xs) {
        return new HashSet<>(Arrays.asList(xs));
    }

    // ---- 发送拦截口径：取不到 talker 仍放行，由真实 talker 兜底 ----

    @Test
    public void sendAllowsWhenWhitelistOff() {
        assertTrue(ScopeGate.allowed(false, Collections.emptySet(), null));
    }

    @Test
    public void sendAllowsWhenTalkerUnknown() {
        assertTrue(ScopeGate.allowed(true, ids("a"), null));
        assertTrue(ScopeGate.allowed(true, ids("a"), ""));
    }

    @Test
    public void sendFiltersByTalker() {
        assertTrue(ScopeGate.allowed(true, ids("a", "b"), "a"));
        assertFalse(ScopeGate.allowed(true, ids("a", "b"), "c"));
    }

    // ---- 显示开关口径：白名单生效却取不到 talker 时必须隐藏（灰度页误显修复）----

    @Test
    public void displayShowsWhenWhitelistOff() {
        assertTrue(ScopeGate.allowedForDisplay(false, Collections.emptySet(), null));
    }

    @Test
    public void displayShowsWhenIdListEmpty() {
        assertTrue(ScopeGate.allowedForDisplay(true, Collections.emptySet(), "a"));
    }

    @Test
    public void displayHidesWhenTalkerUnknown_grayPageBugFix() {
        assertFalse(ScopeGate.allowedForDisplay(true, ids("a", "b"), null));
        assertFalse(ScopeGate.allowedForDisplay(true, ids("a", "b"), ""));
    }

    @Test
    public void displayFiltersByTalker() {
        assertTrue(ScopeGate.allowedForDisplay(true, ids("a", "b"), "a"));
        assertFalse(ScopeGate.allowedForDisplay(true, ids("a", "b"), "c"));
    }
}