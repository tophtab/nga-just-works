package com.justwen.androidnga.base.router;

import java.util.*;

public final class AppRouter {
    public static final List<RouteRequest> navigations = new ArrayList<>();

    public static RouteRequest build(String route) {
        return new RouteRequest(route);
    }

    public static final class RouteRequest {
        public final String route;
        public final Map<String, Object> args = new LinkedHashMap<>();

        public RouteRequest(String route) {
            this.route = route;
        }

        public RouteRequest withInt(String key, int value) {
            args.put(key, value);
            return this;
        }

        public RouteRequest withString(String key, String value) {
            args.put(key, value);
            return this;
        }

        public void navigation() {
            navigations.add(this);
        }
    }
}
