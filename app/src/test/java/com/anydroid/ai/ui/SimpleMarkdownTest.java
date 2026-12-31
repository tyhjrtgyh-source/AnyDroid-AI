package com.anydroid.ai.ui;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SimpleMarkdownTest {

    @Test
    public void testParsesBoldInlineCodeAndFencedCodeBlocks() {
        String md = "# 标题\n"
                + "这是 **加粗** 和 `dumpsys battery` 测试。\n"
                + "```sh\n"
                + "echo hello\n"
                + "id\n"
                + "```\n"
                + "- 列表项 1";

        List<SimpleMarkdown.SpanToken> tokens = SimpleMarkdown.tokenize(md);
        assertFalse(tokens.isEmpty());
        boolean sawHeading = false, sawBold = false, sawInlineCode = false, sawCodeBlock = false;
        for (SimpleMarkdown.SpanToken t : tokens) {
            if (t.type == SimpleMarkdown.TokenType.HEADING && t.text.contains("标题")) sawHeading = true;
            if (t.type == SimpleMarkdown.TokenType.BOLD && "加粗".equals(t.text)) sawBold = true;
            if (t.type == SimpleMarkdown.TokenType.INLINE_CODE && "dumpsys battery".equals(t.text)) sawInlineCode = true;
            if (t.type == SimpleMarkdown.TokenType.CODE_BLOCK && t.text.contains("echo hello")) sawCodeBlock = true;
        }
        assertTrue(sawHeading);
        assertTrue(sawBold);
        assertTrue(sawInlineCode);
        assertTrue(sawCodeBlock);
    }
}
