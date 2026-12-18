package io.github.git13166956007.aster.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class SegmentedRunTextTest {
    @Test
    void preservesUnicodeAndOnlyRewritesTheUnfinishedBlock() throws Exception {
        SegmentedRunText text = new SegmentedRunText(8);
        Map<Integer, String> rows = new TreeMap<>();
        Map<Integer, Integer> writes = new TreeMap<>();
        SegmentedRunText.BlockWriter writer = (index, content) -> {
            rows.put(index, content);
            writes.merge(index, 1, Integer::sum);
            org.junit.jupiter.api.Assertions.assertTrue(content.getBytes(StandardCharsets.UTF_8).length <= 8);
        };
        text.append("你好");
        text.flush(writer);
        text.append("🌞ab中");
        text.flush(writer);
        text.append("文");
        text.flush(writer);
        assertEquals("你好🌞ab中文", String.join("", rows.values()));
        assertEquals(2, writes.get(0));
        assertEquals(1, writes.get(1));
        assertEquals(2, writes.get(2));
    }

    @Test
    void failedWritesAreRetriedWithoutLosingSubsequentBlocks() throws Exception {
        SegmentedRunText text = new SegmentedRunText(4);
        text.append("abcdefghijkl");
        Map<Integer, String> rows = new TreeMap<>();
        AtomicInteger attempts = new AtomicInteger();
        assertThrows(Exception.class, () -> text.flush((index, value) -> {
            if (attempts.incrementAndGet() == 2) throw new Exception("database unavailable");
            rows.put(index, value);
        }));
        text.flush(rows::put);
        assertEquals("abcdefghijkl", String.join("", rows.values()));
        assertEquals(3, rows.size());
    }
}
