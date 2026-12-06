package com.example.trace.demo;

import com.example.trace.async.TracingExecutorService;
import com.example.trace.core.Scope;
import com.example.trace.core.Span;
import com.example.trace.core.Tracer;
import com.example.trace.export.Exporters;
import com.example.trace.export.SpanExporter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Manual SDK instrumentation: nested spans, attributes/events, and the async
 * hand-off that breaks traces when ThreadLocal context is not propagated.
 */
public final class ManualDemo {

    private ManualDemo() {
    }

    public static void main(String[] args) throws Exception {
        List<Span> spans = new ArrayList<>();
        SpanExporter exporter = span -> {
            spans.add(span);
            System.out.printf("[manual] %-22s trace=%s span=%s parent=%s thread=%s%n",
                    span.name(), span.traceId(), span.spanId(),
                    span.parentSpanId() == null ? "-" : span.parentSpanId(),
                    span.attributes().get("thread"));
        };
        Tracer tracer = new Tracer(exporter, null);

        String rootSpanId;
        String rootTraceId;
        try (Scope root = tracer.span("POST /api/order")) {
            rootSpanId = root.span().spanId();
            rootTraceId = root.span().traceId();
            root.span().setAttribute("http.method", "POST")
                    .setAttribute("http.route", "/api/order")
                    .addEvent("request.accepted")
                    .setAttribute("thread", Thread.currentThread().getName());

            try (Scope db = tracer.span("SELECT order")) {
                db.span().setAttribute("db.system", "mysql")
                        .setAttribute("db.statement", "select * from t_order where id=?")
                        .setAttribute("thread", Thread.currentThread().getName());
            }

            ExecutorService pool = new TracingExecutorService(Executors.newFixedThreadPool(2), tracer);
            Future<String> async = pool.submit(() -> {
                try (Scope audit = tracer.span("async.audit")) {
                    audit.span().setAttribute("thread", Thread.currentThread().getName());
                    return tracer.currentContext().traceId();
                }
            });
            String asyncTraceId = async.get();
            pool.shutdown();

            System.out.println("[manual] root traceId   = " + rootTraceId);
            System.out.println("[manual] async traceId  = " + asyncTraceId);
            System.out.println("[manual] context propagated = " + rootTraceId.equals(asyncTraceId));
            if (!rootTraceId.equals(asyncTraceId)) {
                throw new AssertionError("async context was lost");
            }
        }

        Span asyncSpan = spans.stream().filter(s -> "async.audit".equals(s.name())).findFirst().orElseThrow();
        boolean parentOk = rootSpanId.equals(asyncSpan.parentSpanId());
        boolean sameTrace = spans.stream().map(Span::traceId).distinct().count() == 1;
        System.out.println("[manual] async parent is root = " + parentOk + ", single trace = " + sameTrace
                + ", spanCount = " + spans.size());
        if (!parentOk || !sameTrace || spans.size() != 3) {
            throw new AssertionError("manual trace tree is wrong");
        }
        System.out.println("=== MANUAL DEMO PASSED ===");
    }
}
