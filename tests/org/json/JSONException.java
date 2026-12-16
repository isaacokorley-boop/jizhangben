package org.json;

/** 仅供 JVM 单元测试的最小 org.json 实现（不进 APK）。 */
public class JSONException extends Exception {
    public JSONException(String m) { super(m); }
}
