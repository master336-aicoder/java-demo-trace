package com.example.trace.propagation;

import com.example.trace.core.SpanContext;

/**
 * inject = write the current context into outbound headers.
 * extract = rebuild the remote parent context from inbound headers.
 *
 * Every tracing product differs mostly in this class.
 */
public interface Propagator {

    String name();

    void inject(SpanContext context, Carrier carrier);

    SpanContext extract(Carrier carrier);
}
