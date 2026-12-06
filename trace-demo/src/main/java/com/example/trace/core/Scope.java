package com.example.trace.core;

/**
 * An in-process scope. Closing it ends the span and restores the previous
 * current span (see Tracer.end).
 *
 * Teaching simplification: real OpenTelemetry separates "makeCurrent()" scope
 * from "span.end()" because in async code the span may outlive the scope.
 * SkyWalking similarly keeps ContextManager's active span stack independent of
 * the span lifecycle. Here they are merged to keep the demo small.
 */
public final class Scope implements AutoCloseable {

    private final Span span;
    private boolean closed;

    Scope(Span span) {
        this.span = span;
    }

    public Span span() {
        return span;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            span.end();
        }
    }
}
