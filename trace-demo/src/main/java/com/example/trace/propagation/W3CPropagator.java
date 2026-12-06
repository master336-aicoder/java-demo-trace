package com.example.trace.propagation;

import com.example.trace.core.Ids;
import com.example.trace.core.SpanContext;

import java.util.Locale;

/**
 * W3C Trace Context: "00-<32 hex trace-id>-<16 hex parent-id>-<2 hex flags>"
 * plus an optional "tracestate" carrying vendor-specific sampling state.
 *
 * This is the format OpenTelemetry defaults to, and what SkyWalking >= 9,
 * Jaeger and Zipkin all understand today.
 */
public final class W3CPropagator implements Propagator {

    public static final String TRACEPARENT = "traceparent";
    public static final String TRACESTATE = "tracestate";

    @Override
    public String name() {
        return "W3C Trace Context (traceparent + tracestate)";
    }

    @Override
    public void inject(SpanContext context, Carrier carrier) {
        if (context == null || !context.isValid()) {
            return;
        }
        carrier.set(TRACEPARENT, "00-" + context.traceId() + "-" + context.spanId()
                + "-" + (context.sampled() ? "01" : "00"));
        if (context.traceState() != null && !context.traceState().isEmpty()) {
            carrier.set(TRACESTATE, context.traceState());
        }
    }

    @Override
    public SpanContext extract(Carrier carrier) {
        String header = carrier.get(TRACEPARENT);
        if (header == null) {
            return SpanContext.INVALID;
        }
        String[] parts = header.trim().split("-");
        if (parts.length < 4 || !Ids.isHex(parts[0], 2) || "ff".equals(parts[0])) {
            return SpanContext.INVALID;
        }
        String traceId = parts[1].toLowerCase(Locale.ROOT);
        String spanId = parts[2].toLowerCase(Locale.ROOT);
        String flags = parts[3].toLowerCase(Locale.ROOT);
        if (!Ids.isHex(traceId, 32) || !Ids.isHex(spanId, 16) || !Ids.isHex(flags, 2)
                || Ids.isAllZero(traceId) || Ids.isAllZero(spanId)) {
            return SpanContext.INVALID;
        }
        boolean sampled = (Integer.parseInt(flags, 16) & 0x1) == 1;
        // Forward-compatible: version 00 requires exactly 4 fields, newer
        // versions may append more; we only read the first four.
        String state = carrier.get(TRACESTATE);
        return new SpanContext(traceId, spanId, sampled,
                state == null ? "" : state, null);
    }
}
