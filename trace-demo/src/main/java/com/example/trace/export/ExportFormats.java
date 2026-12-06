package com.example.trace.export;

import com.example.trace.core.Ids;
import com.example.trace.core.Span;
import com.example.trace.core.SpanKind;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Three different wire shapes for the SAME spans. This is the most direct way
 * to show what each product actually stores:
 *
 *  - OTLP/JSON (OpenTelemetry, SkyWalking OAP receiver, Jaeger, Zipkin all
 *    accept it now): resource -> scope -> span, with semantic attributes.
 *  - Zipkin v2 JSON: a flat array of spans, tags instead of typed attributes,
 *    microsecond wall-clock timestamps.
 *  - SkyWalking segment JSON: a TraceSegment containing an array of spans with
 *    integer span indexes and explicit SegmentRef for cross-process links.
 *    SkyWalking stores SEGMENTS, not individual spans.
 */
public final class ExportFormats {

    private static final String SERVICE = "trace-demo";

    private ExportFormats() {
    }

    public static String quote(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) {
                        b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
    }

    private static String value(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Number || v instanceof Boolean) {
            return v.toString();
        }
        return quote(v.toString());
    }

    /** Append "key":rawValue, taking care of the comma. Only used on fresh object builders. */
    private static void kv(StringBuilder b, String key, String rawValue) {
        if (b.length() == 0 || b.charAt(b.length() - 1) != '{') {
            b.append(',');
        }
        b.append(quote(key)).append(':').append(rawValue);
    }

    public static String ndjson(Span s) {
        StringBuilder b = new StringBuilder("{");
        kv(b, "traceId", quote(s.traceId()));
        kv(b, "spanId", quote(s.spanId()));
        kv(b, "parentSpanId", s.parentSpanId() == null ? "null" : quote(s.parentSpanId()));
        kv(b, "name", quote(s.name()));
        kv(b, "kind", quote(s.kind().name()));
        kv(b, "sampled", Boolean.toString(s.sampled()));
        kv(b, "startTimeUnixNano", Long.toString(s.startNanos()));
        kv(b, "endTimeUnixNano", Long.toString(s.endNanos()));
        kv(b, "durationMs", String.format(Locale.ROOT, "%.3f", s.durationNanos() / 1_000_000.0));
        kv(b, "status", quote(s.status()));

        StringBuilder a = new StringBuilder("{");
        s.attributes().forEach((k, v) -> kv(a, k, value(v)));
        a.append('}');
        kv(b, "attributes", a.toString());

        StringBuilder e = new StringBuilder("[");
        for (String ev : s.events()) {
            if (e.length() > 1) {
                e.append(',');
            }
            e.append(quote(ev));
        }
        e.append(']');
        kv(b, "events", e.toString());
        return b.append('}').toString();
    }

    public static String otlpJson(List<Span> spans) {
        StringBuilder b = new StringBuilder("{\"resourceSpans\":[{\"resource\":{\"attributes\":[")
                .append("{\"key\":\"service.name\",\"value\":{\"stringValue\":").append(quote(SERVICE))
                .append("}}]},\"scopeSpans\":[{\"scope\":{\"name\":\"mini-tracer\",\"version\":\"1.0\"}")
                .append(",\"spans\":[");
        for (int i = 0; i < spans.size(); i++) {
            if (i > 0) {
                b.append(',');
            }
            appendOtlpSpan(b, spans.get(i));
        }
        return b.append("]}]}]}").toString();
    }

    private static void appendOtlpSpan(StringBuilder b, Span s) {
        b.append('{');
        kv(b, "traceId", quote(s.traceId()));
        kv(b, "spanId", quote(s.spanId()));
        if (s.parentSpanId() != null) {
            kv(b, "parentSpanId", quote(s.parentSpanId()));
        }
        kv(b, "name", quote(s.name()));
        kv(b, "kind", Integer.toString(otlpKind(s.kind())));
        kv(b, "startTimeUnixNano", quote(Long.toString(s.startNanos())));
        kv(b, "endTimeUnixNano", quote(Long.toString(s.endNanos())));

        StringBuilder a = new StringBuilder("[");
        s.attributes().forEach((k, v) -> {
            if (a.length() > 1) {
                a.append(',');
            }
            a.append("{\"key\":").append(quote(k))
                    .append(",\"value\":{\"stringValue\":").append(quote(String.valueOf(v))).append("}}");
        });
        a.append(']');
        kv(b, "attributes", a.toString());
        kv(b, "status", "{\"code\":" + ("ERROR".equals(s.status()) ? 2 : 1) + "}");
        b.append('}');
    }

    private static int otlpKind(SpanKind k) {
        return switch (k) {
            case INTERNAL -> 1;
            case SERVER -> 2;
            case CLIENT -> 3;
            case PRODUCER -> 4;
            case CONSUMER -> 5;
        };
    }

    public static String zipkinJson(List<Span> spans) {
        long baseMicros = System.currentTimeMillis() * 1000L;
        long min = spans.isEmpty() ? 0 : spans.get(0).startNanos();
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < spans.size(); i++) {
            Span s = spans.get(i);
            if (i > 0) {
                b.append(',');
            }
            b.append('{');
            kv(b, "traceId", quote(s.traceId()));
            kv(b, "id", quote(s.spanId()));
            if (s.parentSpanId() != null) {
                kv(b, "parentId", quote(s.parentSpanId()));
            }
            kv(b, "name", quote(s.name()));
            kv(b, "timestamp", Long.toString(baseMicros + (s.startNanos() - min) / 1000));
            kv(b, "duration", Long.toString(s.durationNanos() / 1000));
            String kind = zipkinKind(s.kind());
            if (kind != null) {
                kv(b, "kind", quote(kind));
            }
            kv(b, "localEndpoint", "{\"serviceName\":" + quote(SERVICE) + "}");

            StringBuilder t = new StringBuilder("{");
            s.attributes().forEach((k, v) -> kv(t, k, quote(String.valueOf(v))));
            kv(t, "sampled", quote(Boolean.toString(s.sampled())));
            t.append('}');
            kv(b, "tags", t.toString());
            b.append('}');
        }
        return b.append(']').toString();
    }

    private static String zipkinKind(SpanKind k) {
        return switch (k) {
            case CLIENT -> "CLIENT";
            case SERVER -> "SERVER";
            case PRODUCER -> "PRODUCER";
            case CONSUMER -> "CONSUMER";
            case INTERNAL -> null; // Zipkin omits kind for local spans
        };
    }

    public static String skyWalkingSegmentsJson(List<Span> spans) {
        Map<String, List<Span>> byTrace = new LinkedHashMap<>();
        for (Span s : spans) {
            byTrace.computeIfAbsent(s.traceId(), k -> new ArrayList<>()).add(s);
        }
        StringBuilder b = new StringBuilder("[");
        boolean firstSegment = true;
        for (Map.Entry<String, List<Span>> entry : byTrace.entrySet()) {
            if (!firstSegment) {
                b.append(',');
            }
            firstSegment = false;

            String segmentId = Ids.skyWalkingStyleId();
            String swTraceId = Ids.skyWalkingStyleId();
            List<Span> list = entry.getValue();
            StringBuilder arr = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                Span s = list.get(i);
                if (i > 0) {
                    arr.append(',');
                }
                arr.append('{');
                kv(arr, "spanId", Integer.toString(i));
                kv(arr, "parentSpanId", Integer.toString(indexOfSpan(list, s.parentSpanId())));
                kv(arr, "operationName", quote(s.name()));
                kv(arr, "startTime", Long.toString(s.startNanos() / 1_000_000L));
                kv(arr, "endTime", Long.toString(s.endNanos() / 1_000_000L));
                kv(arr, "spanType", quote(skyWalkingSpanType(s.kind())));
                kv(arr, "component", quote("mini-tracer"));
                kv(arr, "isError", Boolean.toString("ERROR".equals(s.status())));
                arr.append('}');
            }
            arr.append(']');

            b.append('{');
            kv(b, "traceSegmentId", quote(segmentId));
            kv(b, "traceId", quote(swTraceId));
            kv(b, "service", quote(SERVICE));
            kv(b, "serviceInstance", quote("trace-demo@pid" + ProcessHandle.current().pid()));
            kv(b, "spans", arr.toString());
            kv(b, "refs", "[]");
            b.append('}');
        }
        return b.append(']').toString();
    }

    private static int indexOfSpan(List<Span> list, String spanId) {
        if (spanId == null) {
            return -1;
        }
        for (int i = 0; i < list.size(); i++) {
            if (spanId.equals(list.get(i).spanId())) {
                return i;
            }
        }
        return -1;
    }

    private static String skyWalkingSpanType(SpanKind k) {
        return switch (k) {
            case SERVER, CONSUMER -> "Entry";
            case CLIENT, PRODUCER -> "Exit";
            case INTERNAL -> "Local";
        };
    }
}
