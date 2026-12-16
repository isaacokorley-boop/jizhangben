package org.json;

import java.util.*;

/** 仅供 JVM 单元测试的最小 org.json 实现（不进 APK）。 */
public class JSONObject {
    public static final Object NULL = new Object() {
        public String toString() { return "null"; }
    };
    final Map<String, Object> map = new LinkedHashMap<>();
    public JSONObject() {}
    public JSONObject(String s) throws JSONException {
        Object v = new Json.Parser(s).value();
        if (!(v instanceof JSONObject)) throw new JSONException("not object");
        map.putAll(((JSONObject) v).map);
    }
    public JSONObject put(String k, Object v) { map.put(k, v == null ? NULL : v); return this; }
    public JSONObject put(String k, long v) { map.put(k, v); return this; }
    public JSONObject put(String k, int v) { map.put(k, (long) v); return this; }
    public JSONObject put(String k, double v) { map.put(k, v); return this; }
    public JSONObject put(String k, boolean v) { map.put(k, v); return this; }
    public Object remove(String k) { return map.remove(k); }
    public boolean isNull(String k) { return !map.containsKey(k) || map.get(k) == NULL; }
    public String optString(String k) { return optString(k, ""); }
    public String optString(String k, String def) {
        Object v = map.get(k);
        return v == null || v == NULL ? def : String.valueOf(v);
    }
    public long optLong(String k) { return optLong(k, 0); }
    public long optLong(String k, long def) {
        Object v = map.get(k);
        if (v instanceof Number) return ((Number) v).longValue();
        try { return v == null ? def : Long.parseLong(String.valueOf(v)); }
        catch (Exception e) { return def; }
    }
    public int optInt(String k) { return optInt(k, 0); }
    public int optInt(String k, int def) { return (int) optLong(k, def); }
    public boolean optBoolean(String k) { return optBoolean(k, false); }
    public boolean optBoolean(String k, boolean def) {
        Object v = map.get(k);
        if (v instanceof Boolean) return (Boolean) v;
        return v == null ? def : Boolean.parseBoolean(String.valueOf(v));
    }
    public JSONArray optJSONArray(String k) {
        Object v = map.get(k);
        return v instanceof JSONArray ? (JSONArray) v : null;
    }
    public JSONObject optJSONObject(String k) {
        Object v = map.get(k);
        return v instanceof JSONObject ? (JSONObject) v : null;
    }
    public String toString() { return Json.write(this, 0, 0); }
    public String toString(int indent) { return Json.write(this, indent, 0); }
}
