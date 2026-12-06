package com.example.trace.core;

/**
 * Process-wide handle used by javaagent advice. Advice classes are inlined into
 * target bytecode and cannot use constructor injection, so a static registry is
 * the standard solution (SkyWalking calls it ContextManager, OTel calls it
 * GlobalOpenTelemetry).
 */
public final class GlobalTracer {

    private static volatile Tracer tracer;

    private GlobalTracer() {
    }

    public static void set(Tracer t) {
        tracer = t;
    }

    public static Tracer get() {
        return tracer;
    }
}
