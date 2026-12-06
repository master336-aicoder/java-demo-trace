package com.example.trace.propagation;

import com.example.trace.core.Ids;
import com.example.trace.core.SpanContext;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Codec for SkyWalking's "sw8" header:
 *
 *   1-<b64 traceId>-<b64 segmentId>-<spanIndex>-<b64 service>-
 *     <b64 instance>-<b64 endpoint>-<b64 peer>
 *
 * Eight fields separated by '-'. Standard Base64 (which never contains '-')
 * keeps the split unambiguous. The first field is the sample flag.
 */
public final class Sw8Codec {

    public static final String HEADER = "sw8";

    private Sw8Codec() {
    }

    private static String enc(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String dec(String s) {
        return new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8);
    }

    public static String serialize(Sw8Context c) {
        return String.join("-",
                c.sampled() ? "1" : "0",
                enc(c.traceId()),
                enc(c.traceSegmentId()),
                Integer.toString(c.spanId()),
                enc(c.parentService()),
                enc(c.parentInstance()),
                enc(c.parentEndpoint()),
                enc(c.peer()));
    }

    public static Sw8Context deserialize(String header) {
        if (header == null) {
            throw new IllegalArgumentException("sw8 header is null");
        }
        String[] p = header.split("-", -1);
        if (p.length != 8) {
            throw new IllegalArgumentException("sw8 must have 8 fields, got " + p.length + ": " + header);
        }
        return new Sw8Context(
                "1".equals(p[0]),
                dec(p[1]), dec(p[2]), Integer.parseInt(p[3]),
                dec(p[4]), dec(p[5]), dec(p[6]), dec(p[7]));
    }

    /**
     * LOSSY bridge from SkyWalking to a W3C-shaped context. A real hybrid
     * deployment uses a dedicated propagator/bridge (or just speaks OTLP);
     * this exists to make the model mismatch visible in the demo: the
     * structured SkyWalking id is hashed into a 128-bit opaque value and the
     * (segment, index) pair is hashed into a 64-bit span id.
     */
    public static SpanContext adaptToW3C(Sw8Context c) {
        String traceId = Ids.sha256Hex16(c.traceId());
        String spanId = Ids.sha256Hex16(c.traceSegmentId() + ":" + c.spanId()).substring(0, 16);
        return new SpanContext(traceId, spanId, c.sampled(),
                "sw=" + c.parentService() + "," + c.parentEndpoint(), null);
    }

    /** Reverse bridge, also lossy: a W3C context cannot recover segment metadata. */
    public static Sw8Context adaptFromW3C(SpanContext ctx, String service, String instance,
                                          String endpoint, String peer) {
        return new Sw8Context(ctx.sampled(),
                Ids.skyWalkingStyleId(), Ids.skyWalkingStyleId(), 0,
                service, instance, endpoint, peer);
    }
}
