package com.example.trace.core;

import com.example.trace.export.SpanExporter;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * The tracing kernel: an in-process stack of active spans (ThreadLocal),
 * parent/child linking, sampling decision and export on completion.
 *
 * This is the piece that every APM system has to get right, no matter how
 * different their wire format is:
 *   1. what is "current" on this thread,
 *   2. how a child inherits trace identity from its parent,
 *   3. how context survives a thread hand-off.
 */
public final class Tracer {

    @FunctionalInterface
    public interface Sampler {
        boolean shouldSample(String traceId, String spanName);
    }

    public static final Sampler ALWAYS_ON = (traceId, spanName) -> true;

    /** Immutable value passed across threads (see the async package). */
    public static final class ContextSnapshot {
        private final SpanContext context;

        ContextSnapshot(SpanContext context) {
            this.context = context;
        }

        public SpanContext context() {
            return context;
        }
    }

    private final ThreadLocal<Deque<Span>> active = ThreadLocal.withInitial(ArrayDeque::new);
    private final ThreadLocal<SpanContext> attached = new ThreadLocal<>();
    private final SpanExporter exporter;
    private final Sampler sampler;

    public Tracer(SpanExporter exporter, Sampler sampler) {
        this.exporter = Objects.requireNonNull(exporter, "exporter");
        this.sampler = sampler == null ? ALWAYS_ON : sampler;
    }

    public Span startSpan(String name) {
        return startSpan(name, null, SpanKind.INTERNAL);
    }

    public Span startSpan(String name, SpanKind kind) {
        return startSpan(name, null, kind);
    }

    /**
     * Create a span. A non-null parent wins over the thread-local parent;
     * otherwise the current span (or an attached remote context) is used.
     * The sampling decision is inherited from a valid parent and only made
     * for root spans - this is head-based consistent sampling in miniature.
     */
    public Span startSpan(String name, SpanContext parent, SpanKind kind) {
        SpanContext p = parent != null ? parent : currentContext();
        String newTraceId = Ids.nextTraceId();
        boolean sampled = p.isValid() ? p.sampled() : sampler.shouldSample(newTraceId, name);
        String traceId = p.isValid() ? p.traceId() : newTraceId;
        String parentId = p.isValid() ? p.spanId() : null;

        Span span = new Span(this, traceId, Ids.nextSpanId(), parentId,
                name, kind == null ? SpanKind.INTERNAL : kind, sampled);
        active.get().push(span);
        return span;
    }

    /** Convenience: start + make current + auto-end on close. */
    public Scope span(String name) {
        return new Scope(startSpan(name, null, SpanKind.INTERNAL));
    }

    public Scope span(String name, SpanKind kind) {
        return new Scope(startSpan(name, null, kind));
    }

    public Scope span(String name, SpanContext parent, SpanKind kind) {
        return new Scope(startSpan(name, parent, kind));
    }

    public Span current() {
        return active.get().peek();
    }

    /** Context used for propagation. Attached remote contexts are used only when no span is active. */
    public SpanContext currentContext() {
        Span cur = current();
        if (cur != null) {
            return cur.context();
        }
        SpanContext a = attached.get();
        return a != null ? a : SpanContext.INVALID;
    }

    void end(Span span) {
        Deque<Span> stack = active.get();
        if (!stack.isEmpty() && stack.peek() == span) {
            stack.pop();
        } else {
            stack.remove(span);
        }
        exporter.export(span);
    }

    public ContextSnapshot capture() {
        return new ContextSnapshot(currentContext());
    }

    public void attach(ContextSnapshot snapshot) {
        if (snapshot == null || snapshot.context() == null) {
            attached.remove();
        } else {
            attached.set(snapshot.context());
        }
    }

    public void detach() {
        attached.remove();
    }

    public void clearThread() {
        active.get().clear();
        attached.remove();
    }

    public SpanExporter exporter() {
        return exporter;
    }

    public void close() {
        exporter.close();
    }
}
