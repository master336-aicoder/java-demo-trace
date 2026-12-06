package com.example.trace.propagation;

import com.example.trace.core.Ids;
import com.example.trace.core.SpanContext;

import java.util.Locale;

/**
 * Zipkin B3, in both multi-header and single-header forms.
 *
 * B3 predates W3C. It has no tracestate and no version field, and its 64-bit
 * trace ids must be left-padded to 128 bits when bridging into W3C. Sampling
 * is a separate "X-B3-Sampled" header (or the 3rd field of "b3").
 */
public final class B3Propagator implements Propagator {

    private final boolean single;

    private B3Propagator(boolean single) {
        this.single = single;
    }

    public static B3Propagator multi() {
        return new B3Propagator(false);
    }

    public static B3Propagator single() {
        return new B3Propagator(true);
    }

    @Override
    public String name() {
        return single ? "B3 single header" : "B3 multi header";
    }

    @Override
    public void inject(SpanContext context, Carrier carrier) {
        if (context == null || !context.isValid()) {
            return;
        }
        String sampled = context.sampled() ? "1" : "0";
        if (single) {
            String v = context.traceId() + "-" + context.spanId() + "-" + sampled;
            if (context.parentSpanId() != null) {
                v += "-" + context.parentSpanId();
            }
            carrier.set("b3", v);
        } else {
            carrier.set("X-B3-TraceId", context.traceId());
            carrier.set("X-B3-SpanId", context.spanId());
            carrier.set("X-B3-Sampled", sampled);
            if (context.parentSpanId() != null) {
                carrier.set("X-B3-ParentSpanId", context.parentSpanId());
            }
        }
    }

    @Override
    public SpanContext extract(Carrier carrier) {
        String traceId;
        String spanId;
        String sampledValue;
        String parentId = null;

        if (single) {
            String v = carrier.get("b3");
            if (v == null) {
                return SpanContext.INVALID;
            }
            String[] p = v.trim().split("-");
            if (p.length < 3) {
                return SpanContext.INVALID;
            }
            traceId = p[0];
            spanId = p[1];
            sampledValue = p[2];
            if (p.length >= 4) {
                parentId = p[3];
            }
        } else {
            traceId = carrier.get("X-B3-TraceId");
            spanId = carrier.get("X-B3-SpanId");
            sampledValue = carrier.get("X-B3-Sampled");
            parentId = carrier.get("X-B3-ParentSpanId");
            if (traceId == null && carrier.get("b3") != null) {
                return single().extract(carrier);
            }
        }

        if (traceId == null || spanId == null) {
            return SpanContext.INVALID;
        }
        traceId = padTraceId(traceId.toLowerCase(Locale.ROOT));
        spanId = spanId.toLowerCase(Locale.ROOT);
        if (!Ids.isHex(traceId, 32) || !Ids.isHex(spanId, 16)) {
            return SpanContext.INVALID;
        }
        boolean sampled = "1".equals(sampledValue)
                || "true".equalsIgnoreCase(sampledValue)
                || "d".equalsIgnoreCase(carrier.get("X-B3-Flags"));
        return new SpanContext(traceId, spanId, sampled, "", parentId);
    }

    private static String padTraceId(String id) {
        return id.length() == 16 ? "0000000000000000" + id : id;
    }
}
