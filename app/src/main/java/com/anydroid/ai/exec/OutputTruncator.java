package com.anydroid.ai.exec;

public final class OutputTruncator {
    private OutputTruncator() {}

    public static String truncate(String raw, int maxChars) {
        if (raw == null) {
            return "";
        }
        int limit = Math.max(256, maxChars);
        if (raw.length() <= limit) {
            return raw;
        }
        // Keep ~5/16 head (2500 for 8000) and remaining tail (5500 for 8000)
        int headLen = Math.max(64, (limit * 5) / 16);
        int markerReserve = 48;
        int tailLen = Math.max(64, limit - headLen - markerReserve);
        if (headLen + tailLen >= raw.length()) {
            return raw;
        }
        int omitted = raw.length() - headLen - tailLen;
        return raw.substring(0, headLen)
                + "\n...[已截断中间 " + omitted + " 字符]...\n"
                + raw.substring(raw.length() - tailLen);
    }
}
