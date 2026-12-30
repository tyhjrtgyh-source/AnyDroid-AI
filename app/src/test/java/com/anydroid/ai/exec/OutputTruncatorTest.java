package com.anydroid.ai.exec;

import org.junit.Test;
import static org.junit.Assert.*;

public class OutputTruncatorTest {

    @Test
    public void testShortOutputUnchanged() {
        assertEquals("hello world", OutputTruncator.truncate("hello world", 8000));
        assertEquals("", OutputTruncator.truncate(null, 8000));
    }

    @Test
    public void testLargeSingleLineXmlPreservesHeadAndTailWithinBudget() {
        StringBuilder sb = new StringBuilder();
        sb.append("HEAD_MARKER_12345");
        for (int i = 0; i < 50000; i++) {
            sb.append('x');
        }
        sb.append("TAIL_MARKER_98765");
        String out = OutputTruncator.truncate(sb.toString(), 8000);
        assertTrue(out.startsWith("HEAD_MARKER_12345"));
        assertTrue(out.endsWith("TAIL_MARKER_98765"));
        assertTrue(out.contains("已截断"));
        assertTrue("Expected output near 8000 chars, got " + out.length(), out.length() <= 8100);
    }
}
