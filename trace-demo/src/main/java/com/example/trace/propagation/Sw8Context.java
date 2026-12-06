package com.example.trace.propagation;

/**
 * SkyWalking 8.x cross-process propagation model (the "sw8" header).
 *
 * It is NOT a W3C span context. A SkyWalking trace is a graph of
 * TraceSegments; a segment belongs to one JVM thread and contains an array of
 * spans indexed by an integer. The header therefore carries the upstream
 * SEGMENT id and the span INDEX inside that segment, plus service/instance/
 * endpoint/peer metadata used by OAP to build the topology without a lookup.
 */
public final class Sw8Context {

    private final boolean sampled;
    private final String traceId;          // SkyWalking 3-part string id, not 32 hex
    private final String traceSegmentId;   // upstream segment id
    private final int spanId;              // index of the span inside that segment
    private final String parentService;
    private final String parentInstance;
    private final String parentEndpoint;
    private final String peer;

    public Sw8Context(boolean sampled, String traceId, String traceSegmentId, int spanId,
                      String parentService, String parentInstance,
                      String parentEndpoint, String peer) {
        this.sampled = sampled;
        this.traceId = traceId;
        this.traceSegmentId = traceSegmentId;
        this.spanId = spanId;
        this.parentService = parentService;
        this.parentInstance = parentInstance;
        this.parentEndpoint = parentEndpoint;
        this.peer = peer;
    }

    public boolean sampled() {
        return sampled;
    }

    public String traceId() {
        return traceId;
    }

    public String traceSegmentId() {
        return traceSegmentId;
    }

    public int spanId() {
        return spanId;
    }

    public String parentService() {
        return parentService;
    }

    public String parentInstance() {
        return parentInstance;
    }

    public String parentEndpoint() {
        return parentEndpoint;
    }

    public String peer() {
        return peer;
    }

    @Override
    public String toString() {
        return "Sw8Context{sampled=" + sampled + ", traceId='" + traceId
                + "', segment='" + traceSegmentId + "', spanId=" + spanId
                + ", service='" + parentService + "', endpoint='" + parentEndpoint + "'}";
    }
}
