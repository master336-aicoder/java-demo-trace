package com.example.trace.export;

import com.example.trace.core.Span;

/**
 * Where completed spans go. Real systems batch into a bounded queue and
 * export asynchronously; here we keep it synchronous so the demo is
 * deterministic and its output can be asserted on.
 */
public interface SpanExporter extends AutoCloseable {

    void export(Span span);

    @Override
    default void close() {
    }
}
