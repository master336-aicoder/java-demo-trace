package com.example.trace.propagation;

import java.util.Map;
import java.util.TreeMap;

/**
 * Abstraction over HTTP headers / message headers. Real implementations are
 * HttpServletRequest::getHeader, OkHttp Request.Builder::header, Kafka
 * Headers, gRPC Metadata... The point is that propagation only needs get/set.
 */
public interface Carrier {

    String get(String key);

    void set(String key, String value);

    Iterable<String> keys();

    Map<String, String> asMap();

    /** HTTP header names are case-insensitive, hence the TreeMap comparator. */
    static Carrier map() {
        return of(new TreeMap<>(String.CASE_INSENSITIVE_ORDER));
    }

    static Carrier of(Map<String, String> backing) {
        return new Carrier() {
            @Override
            public String get(String key) {
                return backing.get(key);
            }

            @Override
            public void set(String key, String value) {
                backing.put(key, value);
            }

            @Override
            public Iterable<String> keys() {
                return backing.keySet();
            }

            @Override
            public Map<String, String> asMap() {
                return backing;
            }

            @Override
            public String toString() {
                return backing.toString();
            }
        };
    }
}
