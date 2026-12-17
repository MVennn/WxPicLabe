package io.github.MVennn.WxPicLabel.feature.imglabel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** 发送记录复制文本 ↔ 导入动作的编码约定。 */
public class RecordImportTest {

    @Test
    public void parseTextReadsOneLabelPerLineAndPreservesCanonicalCounts() {
        List<RecordImport.Entry> out = RecordImport.parseText(
                "张三\n李四 +2\r\n王五 +3\r\n\r\n  空 格  \n");

        assertEquals(4, out.size());
        assertEquals("张三", out.get(0).label);
        assertEquals(0, out.get(0).n);
        assertEquals("李四", out.get(1).label);
        assertEquals(2, out.get(1).n);
        assertEquals("王五", out.get(2).label);
        assertEquals(3, out.get(2).n);
        assertEquals("  空 格  ", out.get(3).label);
        assertEquals(0, out.get(3).n);
    }

    @Test
    public void onlyCopyStyleNowSuffixIsCounted() {
        List<RecordImport.Entry> out = RecordImport.parseText(
                "A +1\nB +02\nC ++2\nD +0\nE +2147483648\nF +2\nG +2 \nH\n +2");

        for (int i = 0; i < 5; i++) {
            assertEquals(0, out.get(i).n);
        }
        assertEquals(0, out.get(6).n);
        assertEquals("A +1", out.get(0).label);
        assertEquals("B +02", out.get(1).label);
        assertEquals("C ++2", out.get(2).label);
        assertEquals("D +0", out.get(3).label);
        assertEquals("E +2147483648", out.get(4).label);
        assertEquals("F", out.get(5).label);
        assertEquals(2, out.get(5).n);
        assertEquals("G +2 ", out.get(6).label);
        assertEquals("H", out.get(7).label);
        assertEquals(" +2", out.get(8).label);
        assertEquals(0, out.get(8).n);
    }

    @Test
    public void emptyOrNullClipboardImportsNothing() {
        assertEquals(0, RecordImport.parseText(null).size());
        assertEquals(0, RecordImport.parseText("").size());
        assertEquals(0, RecordImport.parseText("\r\n  \n\r").size());
    }

    @Test
    public void encodeAndParseRoundTripSpecialCharactersAndCounts() {
        List<RecordImport.Entry> entries = Arrays.asList(
                new RecordImport.Entry("张三", 2),
                new RecordImport.Entry("a b+c&d=e|f%20&x", 3),
                new RecordImport.Entry(" 前后留白 ", 0),
                new RecordImport.Entry("很长的次数", 2147483647));

        String op = RecordImport.encodeOp("u_2026-12-17_A", 1799999999999L, entries);
        assertNotNull(op);

        RecordImport.Batch batch = RecordImport.parseOp(op);
        assertNotNull(batch);
        assertEquals("u_2026-12-17_A", batch.id);
        assertEquals(1799999999999L, batch.at);
        assertEquals(entries.size(), batch.entries.size());
        for (int i = 0; i < entries.size(); i++) {
            assertEquals(entries.get(i).label, batch.entries.get(i).label);
            assertEquals(entries.get(i).n, batch.entries.get(i).n);
        }
    }

    @Test
    public void malformedOperationIsRejectedAsAWhole() {
        assertNull(RecordImport.parseOp(null));
        assertNull(RecordImport.parseOp("") );
        assertNull(RecordImport.parseOp("d|12"));
        assertNull(RecordImport.parseOp("i||1|a=2"));
        assertNull(RecordImport.parseOp("i|bad id|1|a=2"));
        assertNull(RecordImport.parseOp("i|id|0|a=2"));
        assertNull(RecordImport.parseOp("i|id|-1|a=2"));
        assertNull(RecordImport.parseOp("i|id|1|a=2&&b=3"));
        assertNull(RecordImport.parseOp("i|id|1|a=02"));
        assertNull(RecordImport.parseOp("i|id|1|a=-1"));
        assertNull(RecordImport.parseOp("i|id|1|=2"));
        assertNull(RecordImport.parseOp("i|id|1|a=x"));
        assertNull(RecordImport.parseOp("i|id|1|a=2&b"));
        assertNull(RecordImport.parseOp("i|id|1|%ZZ=2"));
        assertNull(RecordImport.parseOp("i|id|1|a=2&b=3|x"));
    }

    @Test
    public void invalidEncodeInputIsRejected() {
        RecordImport.Entry ok = new RecordImport.Entry("甲", 2);
        assertNull(RecordImport.encodeOp(null, 1, Collections.singletonList(ok)));
        assertNull(RecordImport.encodeOp("bad id", 1, Collections.singletonList(ok)));
        assertNull(RecordImport.encodeOp("id", 0, Collections.singletonList(ok)));
        assertNull(RecordImport.encodeOp("id", 1, Collections.<RecordImport.Entry>emptyList()));
        assertNull(RecordImport.encodeOp("id", 1, Collections.singletonList(new RecordImport.Entry("", 2))));
        assertNull(RecordImport.encodeOp("id", 1, Collections.singletonList(new RecordImport.Entry("甲", -1))));
    }

    @Test
    public void atMostSixHundredLabelsCanBeImported() {
        List<RecordImport.Entry> entries = new ArrayList<>();
        for (int i = 0; i < RecordImport.MAX_LINES; i++) {
            entries.add(new RecordImport.Entry("甲" + i, i % 4));
        }
        assertEquals(RecordImport.MAX_LINES, entries.size());
        String op = RecordImport.encodeOp("limit", 1, entries);
        assertNotNull(op);
        RecordImport.Batch batch = RecordImport.parseOp(op);
        assertNotNull(batch);
        assertEquals(RecordImport.MAX_LINES, batch.entries.size());

        entries.add(new RecordImport.Entry("too many", 0));
        assertNull(RecordImport.encodeOp("limit", 1, entries));
        StringBuilder over = new StringBuilder("i|limit|1|");
        for (int i = 0; i < RecordImport.MAX_LINES; i++) {
            if (i > 0) over.append('&');
            over.append("a=0");
        }
        over.append("&b=0");
        assertNull(RecordImport.parseOp(over.toString()));
    }

    @Test
    public void rangeOpKeepsSubmissionTimeAndDistributesHistoricalTimes() {
        List<RecordImport.Entry> entries = RecordImport.parseText("旧|甲&= +2\n旧乙 +3\n旧丙");
        long submittedAt = 2_000_000_000_000L;
        long startAt = 1_600_000_000_000L;
        long endAt = startAt + 86_400_000L;

        String op = RecordImport.encodeRangeOp("old_1", submittedAt, startAt, endAt, entries);
        assertNotNull(op);
        assertTrue(op.startsWith("j|"));
        assertTrue(RecordImport.isImportOp(op));
        assertFalse(RecordImport.isImportOp("d|1"));

        RecordImport.Batch batch = RecordImport.parseOp(op);
        assertNotNull(batch);
        assertEquals("old_1", batch.id);
        assertEquals(submittedAt, batch.at);
        assertEquals(3, batch.entries.size());
        assertEquals("旧|甲&=", batch.entries.get(0).label);
        assertEquals(2, batch.entries.get(0).n);
        assertEquals(startAt, batch.timeAt(0));
        assertEquals(startAt + 43_200_000L, batch.timeAt(1));
        assertEquals(endAt, batch.timeAt(2));

        // 单条仍取范围起点；旧 i| 格式没有时间数组时所有行继续沿用提交时刻。
        RecordImport.Batch single = RecordImport.parseOp(
                RecordImport.encodeRangeOp("old_2", submittedAt, startAt, endAt, entries.subList(0, 1)));
        assertNotNull(single);
        assertEquals(startAt, single.timeAt(0));
        RecordImport.Batch legacy = RecordImport.parseOp(RecordImport.encodeOp("now", submittedAt, entries));
        assertNotNull(legacy);
        assertEquals(submittedAt, legacy.at);
        assertEquals(submittedAt, legacy.timeAt(0));
        assertEquals(submittedAt, legacy.timeAt(2));
    }

    @Test
    public void rejectsInvalidOrMalformedRangeOps() {
        List<RecordImport.Entry> entries = RecordImport.parseText("甲 +2");
        long submittedAt = 2_000_000_000_000L;
        long startAt = 1_600_000_000_000L;
        assertNull(RecordImport.encodeRangeOp("old", 0L, startAt, startAt, entries));
        assertNull(RecordImport.encodeRangeOp("old", submittedAt, 0L, startAt, entries));
        assertNull(RecordImport.encodeRangeOp("old", submittedAt, startAt, startAt - 1L, entries));
        assertNull(RecordImport.encodeRangeOp("bad id", submittedAt, startAt, startAt, entries));
        assertNull(RecordImport.encodeRangeOp("old", submittedAt, startAt, startAt, Collections.emptyList()));
        assertNull(RecordImport.parseOp("j|old|2000|1600|1599|a=2"));
        assertNull(RecordImport.parseOp("j|old|2000|0|1600|a=2"));
        assertNull(RecordImport.parseOp("j|old|x|1600|1600|a=2"));
        assertNull(RecordImport.parseOp("j|old|2000|1600|1600|"));
        assertNull(RecordImport.parseOp("j|old|2000|1600|1600|a=2&bad"));
    }
}
