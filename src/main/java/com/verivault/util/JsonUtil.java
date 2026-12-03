package com.verivault.util;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight zero-dependency JSON parser (for flat request payloads) and serializer
 * so the Java backend compiles and runs cleanly on any JDK 11+ without external JARs.
 */
public final class JsonUtil {
    private JsonUtil() {}

    public static String escape(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b");  break;
                case '\f': sb.append("\\f");  break;
                case '\n': sb.append("\\n");  break;
                case '\r': sb.append("\\r");  break;
                case '\t': sb.append("\\t");  break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    public static String str(String value) {
        return value == null ? "null" : "\"" + escape(value) + "\"";
    }

    public static String mapToJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (!first) sb.append(",");
            first = false;
            sb.append(str(entry.getKey())).append(":").append(valueToJson(entry.getValue()));
        }
        sb.append("}");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    public static String valueToJson(Object value) {
        if (value == null) return "null";
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value instanceof String) return str((String) value);
        if (value instanceof Map) return mapToJson((Map<String, Object>) value);
        if (value instanceof List) {
            StringBuilder sb = new StringBuilder("[");
            List<?> list = (List<?>) value;
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(valueToJson(list.get(i)));
            }
            sb.append("]");
            return sb.toString();
        }
        return str(value.toString());
    }

    /**
     * Parses a flat JSON object (string, number, boolean, null values) into a String->String map.
     */
    public static Map<String, String> parseFlatObject(String json) {
        Map<String, String> result = new HashMap<>();
        if (json == null) return result;
        String trimmed = json.trim();
        if (trimmed.length() < 2 || trimmed.charAt(0) != '{' || trimmed.charAt(trimmed.length() - 1) != '}') {
            return result;
        }
        int i = 1;
        int len = trimmed.length() - 1;
        while (i < len) {
            i = skipWs(trimmed, i, len);
            if (i >= len) break;
            if (trimmed.charAt(i) == ',') { i++; continue; }
            if (trimmed.charAt(i) != '"') break;
            int[] keyEnd = new int[1];
            String key = readQuoted(trimmed, i, keyEnd);
            i = skipWs(trimmed, keyEnd[0], len);
            if (i >= len || trimmed.charAt(i) != ':') break;
            i = skipWs(trimmed, i + 1, len);
            if (i >= len) break;
            String val;
            if (trimmed.charAt(i) == '"') {
                int[] valEnd = new int[1];
                val = readQuoted(trimmed, i, valEnd);
                i = valEnd[0];
            } else {
                int start = i;
                while (i < len && trimmed.charAt(i) != ',' && trimmed.charAt(i) != '}') {
                    i++;
                }
                val = trimmed.substring(start, i).trim();
                if ("null".equals(val)) val = null;
            }
            result.put(key, val);
        }
        return result;
    }

    private static int skipWs(String s, int idx, int len) {
        while (idx < len && Character.isWhitespace(s.charAt(idx))) idx++;
        return idx;
    }

    private static String readQuoted(String s, int startQuote, int[] outNextIndex) {
        StringBuilder sb = new StringBuilder();
        int i = startQuote + 1;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '\\' && i < s.length()) {
                char esc = s.charAt(i++);
                switch (esc) {
                    case '"':  sb.append('"');  break;
                    case '\\': sb.append('\\'); break;
                    case 'n':  sb.append('\n'); break;
                    case 'r':  sb.append('\r'); break;
                    case 't':  sb.append('\t'); break;
                    default:   sb.append(esc);
                }
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        outNextIndex[0] = i;
        return sb.toString();
    }
}
