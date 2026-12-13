package gov.anzong.androidnga.base.util;
import java.util.*;
public final class PreferenceUtils {
    public static final Map<String,String> data = new HashMap<>();
    public static String getData(String key, String fallback) { return data.getOrDefault(key, fallback); }
    public static void putData(String key, String value) { data.put(key, value); }
}
