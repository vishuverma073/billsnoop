package com.billsnoop.util;

import java.util.ArrayList;
import java.util.List;

/** Text helpers for the built-in PDF fonts, which only cover the Latin-1 range. */
final class PdfText {
    private PdfText() {
    }

    /** Replaces characters the standard Helvetica font cannot encode. */
    static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            if (c == '₹') {
                sb.append("Rs.");
            } else if (c == '\n' || c == '\r' || c == '\t') {
                sb.append(' ');
            } else {
                sb.append(c >= 32 && c <= 126 ? c : '?');
            }
        }
        return sb.toString();
    }

    /** Breaks text into lines of at most maxChars characters, on word boundaries. */
    static List<String> wrap(String text, int maxChars) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : sanitize(text).split(" +")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > maxChars) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }
}
