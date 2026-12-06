package com.example.trace.core;

import java.util.Objects;

/**
 * The propagation context, modelled after W3C Trace Context:
 * version + trace-id + parent-id + trace-flags + tracestate.
 *
 * Note the semantic difference with a Span: the span-id carried here is the
 * id of the UPSTREAM span. When a receiver extracts it, it becomes the
 * parentSpanId of the newly created span.
 */
public final class SpanContext {

    public static final SpanContext INVALID = new SpanContext(
            "00000000000000000000000000000000", "0000000000000000", false, "", null);

    private final String traceId;
    private final String spanId;
    private final boolean sampled;
    private final String traceState;
    private final String parentSpanId;

    public SpanContext(String traceId, String spanId, boolean sampled,
                       String traceState, String parentSpanId) {
        this.traceId = traceId;
        this.spanId = spanId;
        this.sampled = sampled;
        this.traceState = traceState == null ? "" : traceState;
        this.parentSpanId = parentSpanId;
    }

    public String traceId() {
        return traceId;
    }

    public String spanId() {
        return spanId;
    }

    public boolean sampled() {
        return sampled;
    }

    public String traceState() {
        return traceState;
    }

    public String parentSpanId() {
        return parentSpanId;
    }

    public boolean isValid() {
        return Ids.isHex(traceId, 32) && Ids.isHex(spanId, 16)
                && !Ids.isAllZero(traceId) && !Ids.isAllZero(spanId);
    }

    public SpanContext withSampled(boolean s) {
        return new SpanContext(traceId, spanId, s, traceState, parentSpanId);
    }

    public SpanContext withTraceState(String s) {
        return new SpanContext(traceId, spanId, sampled, s, parentSpanId);
    }

    public SpanContext withParentSpanId(String s) {
        return new SpanContext(traceId, spanId, sampled, traceState, s);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof SpanContext c)) {
            return false;
        }
        return sampled == c.sampled
                && Objects.equals(traceId, c.traceId)
                && Objects.equals(spanId, c.spanId)
                && Objects.equals(traceState, c.traceState);
    }

    @Override
    public int hashCode() {
        return Objects.hash(traceId, spanId, sampled, traceState);
    }

    @Override
    public String toString() {
        return "SpanContext{traceId=" + traceId + ", spanId=" + spanId
                + ", sampled=" + sampled + ", tracestate='" + traceState + "'}";
    }
}
