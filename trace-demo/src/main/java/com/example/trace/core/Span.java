package com.example.trace.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A unit of work. Deliberately close to the OpenTelemetry Span data model:
 * identity + parent + kind + timing + attributes + events + status.
 *
 * A span is NOT the same thing as a propagation context. The context travels
 * across process boundaries; the span stays at home and is exported later.
 */
public final class Span {

    private final Tracer tracer;
    private final String traceId;
    private final String spanId;
    private final String parentSpanId;
    private final String name;
    private final SpanKind kind;
    private final long startNanos;
    private final boolean sampled;

    private long endNanos;
    private boolean ended;
    private String status = "UNSET";
    private final Map<String, Object> attributes = new LinkedHashMap<>();
    private final List<String> events = new ArrayList<>();

    Span(Tracer tracer, String traceId, String spanId, String parentSpanId,
         String name, SpanKind kind, boolean sampled) {
        this.tracer = tracer;
        this.traceId = traceId;
        this.spanId = spanId;
        this.parentSpanId = parentSpanId;
        this.name = name;
        this.kind = kind;
        this.sampled = sampled;
        this.startNanos = System.nanoTime();
    }

    public Span setAttribute(String key, Object value) {
        attributes.put(key, value);
        return this;
    }

    public Span addEvent(String event) {
        events.add(event);
        return this;
    }

    public Span setStatus(String status) {
        this.status = status;
        return this;
    }

    public String traceId() {
        return traceId;
    }

    public String spanId() {
        return spanId;
    }

    public String parentSpanId() {
        return parentSpanId;
    }

    public String name() {
        return name;
    }

    public SpanKind kind() {
        return kind;
    }

    public boolean sampled() {
        return sampled;
    }

    public long startNanos() {
        return startNanos;
    }

    public long endNanos() {
        return endNanos;
    }

    public long durationNanos() {
        return endNanos - startNanos;
    }

    public String status() {
        return status;
    }

    public boolean isEnded() {
        return ended;
    }

    public Map<String, Object> attributes() {
        return Collections.unmodifiableMap(attributes);
    }

    public List<String> events() {
        return Collections.unmodifiableList(events);
    }

    public SpanContext context() {
        return new SpanContext(traceId, spanId, sampled, "", parentSpanId);
    }

    /** End the span, detach it from the current thread and hand it to the exporter. */
    public void end() {
        if (ended) {
            return;
        }
        ended = true;
        endNanos = System.nanoTime();
        tracer.end(this);
    }
}
