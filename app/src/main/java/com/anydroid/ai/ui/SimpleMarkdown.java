package com.anydroid.ai.ui;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import java.util.ArrayList;
import java.util.List;

/**
 * Zero-dependency lightweight Markdown tokenizer & Spannable renderer (~160 lines pure Java).
 * Safely handles partial/unclosed tokens during live SSE streaming.
 */
public final class SimpleMarkdown {
    public enum TokenType {
        TEXT,
        HEADING,
        BOLD,
        ITALIC,
        INLINE_CODE,
        CODE_BLOCK
    }

    public static final class SpanToken {
        public final TokenType type;
        public final String text;

        public SpanToken(TokenType type, String text) {
            this.type = type;
            this.text = text != null ? text : "";
        }
    }

    private SimpleMarkdown() {}

    public static List<SpanToken> tokenize(String raw) {
        List<SpanToken> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;

        String[] lines = raw.replace("\r\n", "\n").split("\n", -1);
        boolean inCode = false;
        StringBuilder codeBuf = new StringBuilder();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                if (!inCode) {
                    inCode = true;
                    codeBuf.setLength(0);
                } else {
                    inCode = false;
                    out.add(new SpanToken(TokenType.CODE_BLOCK, codeBuf.toString()));
                    if (i < lines.length - 1) out.add(new SpanToken(TokenType.TEXT, "\n"));
                }
                continue;
            }
            if (inCode) {
                if (codeBuf.length() > 0) codeBuf.append('\n');
                codeBuf.append(line);
                continue;
            }

            if (trimmed.startsWith("### ") || trimmed.startsWith("## ") || trimmed.startsWith("# ")) {
                int sp = trimmed.indexOf(' ');
                String h = trimmed.substring(sp + 1).trim();
                out.add(new SpanToken(TokenType.HEADING, h));
            } else {
                String work = line;
                if (work.startsWith("- ") || work.startsWith("* ")) {
                    work = "• " + work.substring(2);
                }
                parseInline(work, out);
            }
            if (i < lines.length - 1) {
                out.add(new SpanToken(TokenType.TEXT, "\n"));
            }
        }
        if (inCode && codeBuf.length() > 0) {
            out.add(new SpanToken(TokenType.CODE_BLOCK, codeBuf.toString()));
        }
        return out;
    }

    private static void parseInline(String line, List<SpanToken> out) {
        int i = 0;
        int n = line.length();
        StringBuilder plain = new StringBuilder();

        while (i < n) {
            char c = line.charAt(i);
            if (c == '`') {
                int end = line.indexOf('`', i + 1);
                if (end > i + 1) {
                    flushPlain(plain, out);
                    out.add(new SpanToken(TokenType.INLINE_CODE, line.substring(i + 1, end)));
                    i = end + 1;
                    continue;
                }
            } else if (c == '*' && i + 1 < n && line.charAt(i + 1) == '*') {
                int end = line.indexOf("**", i + 2);
                if (end > i + 2) {
                    flushPlain(plain, out);
                    out.add(new SpanToken(TokenType.BOLD, line.substring(i + 2, end)));
                    i = end + 2;
                    continue;
                }
            } else if (c == '*') {
                int end = line.indexOf('*', i + 1);
                if (end > i + 1 && (i + 1 >= n || line.charAt(i + 1) != ' ')) {
                    flushPlain(plain, out);
                    out.add(new SpanToken(TokenType.ITALIC, line.substring(i + 1, end)));
                    i = end + 1;
                    continue;
                }
            }
            plain.append(c);
            i++;
        }
        flushPlain(plain, out);
    }

    private static void flushPlain(StringBuilder plain, List<SpanToken> out) {
        if (plain.length() > 0) {
            out.add(new SpanToken(TokenType.TEXT, plain.toString()));
            plain.setLength(0);
        }
    }

    public static CharSequence render(String raw, ThemePalette palette) {
        if (raw == null || raw.isEmpty()) return "";
        ThemePalette p = palette != null ? palette : ThemePalette.DARK;
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (SpanToken t : tokenize(raw)) {
            int start = sb.length();
            sb.append(t.text);
            int end = sb.length();
            if (end <= start) continue;

            if (t.type == TokenType.HEADING) {
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(1.08f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(p.accent), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (t.type == TokenType.BOLD) {
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (t.type == TokenType.ITALIC) {
                sb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (t.type == TokenType.INLINE_CODE) {
                sb.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new BackgroundColorSpan(p.bgCodeBlock), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(p.textCode), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (t.type == TokenType.CODE_BLOCK) {
                sb.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(0.90f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new BackgroundColorSpan(p.bgCodeBlock), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(p.textCode), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sb;
    }
}
