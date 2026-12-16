package org.json;

import java.util.*;

/** 仅供 JVM 单元测试的最小 org.json 实现（不进 APK，APK 用安卓系统自带 org.json）。 */
final class Json {
    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }
    static String write(Object v, int indent, int level) {
        if (v == null || v == JSONObject.NULL) return "null";
        if (v instanceof String) return quote((String) v);
        if (v instanceof Boolean || v instanceof Number) return v.toString();
        String pad = indent > 0 ? "\n" + " ".repeat(indent * (level + 1)) : "";
        String padEnd = indent > 0 ? "\n" + " ".repeat(indent * level) : "";
        String sep = indent > 0 ? ": " : ":";
        if (v instanceof JSONObject) {
            Map<String, Object> m = ((JSONObject) v).map;
            if (m.isEmpty()) return "{}";
            StringBuilder b = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<String, Object> e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                b.append(pad).append(quote(e.getKey())).append(sep)
                 .append(write(e.getValue(), indent, level + 1));
            }
            return b.append(padEnd).append('}').toString();
        }
        if (v instanceof JSONArray) {
            List<Object> l = ((JSONArray) v).list;
            if (l.isEmpty()) return "[]";
            StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) b.append(',');
                b.append(pad).append(write(l.get(i), indent, level + 1));
            }
            return b.append(padEnd).append(']').toString();
        }
        return quote(String.valueOf(v));
    }

    static final class Parser {
        final String s; int i;
        Parser(String s) { this.s = s; }
        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        Object value() throws JSONException {
            ws();
            if (i >= s.length()) throw new JSONException("eof");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return JSONObject.NULL; }
            return number();
        }
        JSONObject object() throws JSONException {
            JSONObject o = new JSONObject();
            i++; ws();
            if (i < s.length() && s.charAt(i) == '}') { i++; return o; }
            while (true) {
                ws(); String k = string(); ws();
                if (i >= s.length() || s.charAt(i) != ':') throw new JSONException("expect :");
                i++; o.map.put(k, value()); ws();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == '}') { i++; return o; }
                throw new JSONException("expect , or }");
            }
        }
        JSONArray array() throws JSONException {
            JSONArray a = new JSONArray();
            i++; ws();
            if (i < s.length() && s.charAt(i) == ']') { i++; return a; }
            while (true) {
                a.list.add(value()); ws();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == ']') { i++; return a; }
                throw new JSONException("expect , or ]");
            }
        }
        String string() throws JSONException {
            if (s.charAt(i) != '"') throw new JSONException("expect string");
            i++; StringBuilder b = new StringBuilder();
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\' && i < s.length()) {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break;
                        case 'r': b.append('\r'); break;
                        case 't': b.append('\t'); break;
                        case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
            throw new JSONException("unterminated string");
        }
        Object number() throws JSONException {
            int start = i;
            while (i < s.length() && "-+0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            String n = s.substring(start, i);
            try {
                if (n.contains(".") || n.contains("e") || n.contains("E"))
                    return Double.parseDouble(n);
                try { return Long.parseLong(n); }
                catch (NumberFormatException e) { return Double.parseDouble(n); }
            } catch (Exception e) { throw new JSONException("bad number " + n); }
        }
    }
}
