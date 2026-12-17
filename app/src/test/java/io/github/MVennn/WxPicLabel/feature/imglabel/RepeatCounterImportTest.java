package io.github.MVennn.WxPicLabel.feature.imglabel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

/** 微信进程侧真实 applyEdits 重放：只替换 SharedPreferences 为内存实现。 */
public class RepeatCounterImportTest {
    private static final String EVENT = "e:";
    private static final String KEY_SEQ = "__seq";
    private static final String KEY_MIGRATED = "__migrated";
    private static final String IMPORT_DONE = "__import_done:";

    @Test
    public void importedBatchIsAppendedAndDirectReplayIsIdempotent() {
        MemPrefs prefs = new MemPrefs();
        prefs.put(KEY_MIGRATED, true);
        prefs.put(KEY_SEQ, 7L);
        RepeatCounter counter = new RepeatCounter(prefs);
        long at = 1700000000000L;
        String op = RecordImport.encodeOp("batch1", at,
                RecordImport.parseText("张三\n李四 +2\n王五 +3"));
        assertNotNull(op);

        assertTrue(counter.applyEdits(Collections.singleton(op)));
        List<RepeatCounter.Event> events = counter.events();
        assertEquals(3, events.size());
        assertEquals(8L, events.get(0).seq);
        assertEquals("张三", events.get(0).label);
        assertEquals(0, events.get(0).n);
        assertEquals(at, events.get(0).at);
        assertEquals("ibatch1", events.get(0).batch);
        assertEquals("李四", events.get(1).label);
        assertEquals(2, events.get(1).n);
        assertEquals("王五", events.get(2).label);
        assertEquals(3, events.get(2).n);
        assertEquals(10L, prefs.peek(KEY_SEQ));
        assertTrue(prefs.contains(IMPORT_DONE + "batch1"));

        // 即使 App 把同一批动作再交一次（没有先经 token 拦截），标记也必须挡住重复追加。
        assertFalse(counter.applyEdits(Collections.singleton(op)));
        assertEquals(3, counter.events().size());
        assertEquals(10L, prefs.peek(KEY_SEQ));

        String next = RecordImport.encodeOp("batch2", at + 1000L,
                RecordImport.parseText("王五 +4\n赵六"));
        assertTrue(counter.applyEdits(Collections.singleton(next)));
        events = counter.events();
        assertEquals(5, events.size());
        assertEquals("王五", events.get(3).label);
        assertEquals(4, events.get(3).n);
        assertEquals(11L, events.get(3).seq);
        assertEquals("赵六", events.get(4).label);
        assertEquals(0, events.get(4).n);
        assertEquals(12L, prefs.peek(KEY_SEQ));
    }

    @Test
    public void clearingRecordsDoesNotResurrectAnAppliedImportBatch() {
        MemPrefs prefs = new MemPrefs();
        prefs.put(KEY_MIGRATED, true);
        prefs.put(KEY_SEQ, 7L);
        RepeatCounter counter = new RepeatCounter(prefs);
        String oldOp = RecordImport.encodeOp("batch1", 1700000000000L,
                RecordImport.parseText("张三\n李四 +2"));
        assertTrue(counter.applyEdits(Collections.singleton(oldOp)));
        assertEquals(2, counter.events().size());

        assertTrue(counter.applyReset("clear-once"));
        assertEquals(0, counter.events().size());
        assertEquals(9L, prefs.peek(KEY_SEQ));
        assertTrue(prefs.contains(IMPORT_DONE + "batch1"));

        assertFalse(counter.applyEdits(Collections.singleton(oldOp)));
        assertEquals(0, counter.events().size());

        String newOp = RecordImport.encodeOp("batch2", 1700000001000L,
                RecordImport.parseText("王五 +3"));
        assertTrue(counter.applyEdits(Collections.singleton(newOp)));
        List<RepeatCounter.Event> events = counter.events();
        assertEquals(1, events.size());
        assertEquals("王五", events.get(0).label);
        assertEquals(3, events.get(0).n);
        assertEquals(10L, events.get(0).seq);
    }

    @Test
    public void historicalRangeImportPersistsEachEventTimeAndReplaysOnce() {
        MemPrefs prefs = new MemPrefs();
        prefs.put(KEY_MIGRATED, true);
        prefs.put(KEY_SEQ, 7L);
        RepeatCounter counter = new RepeatCounter(prefs);
        long submittedAt = 1700000000000L;
        long startAt = 1600000000000L;
        long endAt = startAt + 86_400_000L;
        String op = RecordImport.encodeRangeOp("oldrange", submittedAt, startAt, endAt,
                RecordImport.parseText("旧甲 +2\n旧乙 +3\n旧丙"));

        assertTrue(counter.applyEdits(Collections.singleton(op)));
        List<RepeatCounter.Event> events = counter.events();
        assertEquals(3, events.size());
        assertEquals(8L, events.get(0).seq);
        assertEquals(startAt, events.get(0).at);
        assertEquals("旧甲", events.get(0).label);
        assertEquals(2, events.get(0).n);
        assertEquals(9L, events.get(1).seq);
        assertEquals(startAt + 43_200_000L, events.get(1).at);
        assertEquals("旧乙", events.get(1).label);
        assertEquals(3, events.get(1).n);
        assertEquals(10L, events.get(2).seq);
        assertEquals(endAt, events.get(2).at);
        assertEquals("旧丙", events.get(2).label);
        assertEquals(0, events.get(2).n);
        assertEquals("ioldrange", events.get(2).batch);
        assertEquals(10L, prefs.peek(KEY_SEQ));
        assertTrue(prefs.contains(IMPORT_DONE + "oldrange"));

        assertFalse(counter.applyEdits(Collections.singleton(op)));
        assertEquals(3, counter.events().size());
        assertEquals(10L, prefs.peek(KEY_SEQ));
    }

    /** 只实现 RepeatCounter 用到的 SharedPreferences 行为，不启动 Android 运行时。 */
    private static final class MemPrefs implements SharedPreferences {
        private final LinkedHashMap<String, Object> data = new LinkedHashMap<>();

        void put(String key, Object value) { data.put(key, value); }
        Object peek(String key) { return data.get(key); }

        @Override public Map<String, ?> getAll() { return new HashMap<>(data); }
        @Override public String getString(String key, String defValue) {
            Object value = data.get(key);
            return value instanceof String ? (String) value : defValue;
        }
        @Override public Set<String> getStringSet(String key, Set<String> defValues) {
            Object value = data.get(key);
            if (!(value instanceof Set)) return defValues;
            return new HashSet<>((Set<String>) value);
        }
        @Override public int getInt(String key, int defValue) {
            Object value = data.get(key);
            return value instanceof Integer ? (Integer) value : defValue;
        }
        @Override public long getLong(String key, long defValue) {
            Object value = data.get(key);
            return value instanceof Long ? (Long) value : defValue;
        }
        @Override public float getFloat(String key, float defValue) {
            Object value = data.get(key);
            return value instanceof Float ? (Float) value : defValue;
        }
        @Override public boolean getBoolean(String key, boolean defValue) {
            Object value = data.get(key);
            return value instanceof Boolean ? (Boolean) value : defValue;
        }
        @Override public boolean contains(String key) { return data.containsKey(key); }
        @Override public SharedPreferences.Editor edit() { return new MemEditor(this); }
        @Override public void registerOnSharedPreferenceChangeListener(
                OnSharedPreferenceChangeListener listener) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(
                OnSharedPreferenceChangeListener listener) { }
    }

    private static final class MemEditor implements SharedPreferences.Editor {
        private static final Object REMOVED = new Object();
        private final MemPrefs owner;
        private final LinkedHashMap<String, Object> pending = new LinkedHashMap<>();
        private boolean clear;

        MemEditor(MemPrefs owner) { this.owner = owner; }
        @Override public SharedPreferences.Editor putString(String key, String value) { pending.put(key, value); return this; }
        @Override public SharedPreferences.Editor putStringSet(String key, Set<String> values) {
            pending.put(key, values == null ? null : new HashSet<>(values));
            return this;
        }
        @Override public SharedPreferences.Editor putInt(String key, int value) { pending.put(key, value); return this; }
        @Override public SharedPreferences.Editor putLong(String key, long value) { pending.put(key, value); return this; }
        @Override public SharedPreferences.Editor putFloat(String key, float value) { pending.put(key, value); return this; }
        @Override public SharedPreferences.Editor putBoolean(String key, boolean value) { pending.put(key, value); return this; }
        @Override public SharedPreferences.Editor remove(String key) { pending.put(key, REMOVED); return this; }
        @Override public SharedPreferences.Editor clear() { clear = true; return this; }
        @Override public boolean commit() { apply(); return true; }
        @Override public void apply() {
            if (clear) owner.data.clear();
            for (Map.Entry<String, Object> entry : pending.entrySet()) {
                if (entry.getValue() == REMOVED) {
                    owner.data.remove(entry.getKey());
                } else {
                    owner.data.put(entry.getKey(), entry.getValue());
                }
            }
            pending.clear();
            clear = false;
        }
    }
}
