package org.json;

import java.util.*;

/** 仅供 JVM 单元测试的最小 org.json 实现（不进 APK）。 */
public class JSONArray {
    final List<Object> list = new ArrayList<>();
    public JSONArray() {}
    public JSONArray(String s) throws JSONException {
        Object v = new Json.Parser(s).value();
        if (!(v instanceof JSONArray)) throw new JSONException("not array");
        list.addAll(((JSONArray) v).list);
    }
    public JSONArray(Collection<?> c) { list.addAll(c); }
    public JSONArray put(Object v) { list.add(v == null ? JSONObject.NULL : v); return this; }
    public int length() { return list.size(); }
    public JSONObject optJSONObject(int i) {
        Object v = i >= 0 && i < list.size() ? list.get(i) : null;
        return v instanceof JSONObject ? (JSONObject) v : null;
    }
    public Object remove(int i) { return list.remove(i); }
    public String toString() { return Json.write(this, 0, 0); }
    public String toString(int indent) { return Json.write(this, indent, 0); }
}
