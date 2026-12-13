package com.alibaba.android.arouter.launcher;
import java.util.*;
public final class ARouter {
    private static final ARouter INSTANCE = new ARouter();
    public static final List<Postcard> navigations = new ArrayList<>();
    public static ARouter getInstance() { return INSTANCE; }
    public Postcard build(String route) { return new Postcard(route); }
    public static final class Postcard {
        public final String route;
        public final Map<String,Object> args = new LinkedHashMap<>();
        public Postcard(String route) { this.route = route; }
        public Postcard withInt(String key, int value) { args.put(key, value); return this; }
        public Postcard withString(String key, String value) { args.put(key, value); return this; }
        public void navigation() { navigations.add(this); }
    }
}
