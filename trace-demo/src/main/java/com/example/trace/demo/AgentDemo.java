package com.example.trace.demo;

import com.example.trace.core.GlobalTracer;
import com.example.trace.core.Span;
import com.example.trace.core.Tracer;
import com.example.trace.export.SpanExporter;

import java.util.ArrayList;
import java.util.List;

/**
 * Run with: java -javaagent:build/trace-agent.jar -cp build/classes ...AgentDemo
 * The assertion below fails loudly if the agent did not rewrite BusinessService.
 */
public final class AgentDemo {

    private AgentDemo() {
    }

    public static void main(String[] args) {
        List<Span> spans = new ArrayList<>();
        SpanExporter exporter = span -> {
            spans.add(span);
            System.out.printf("[agent] name=%-12s trace=%s parent=%s %.3fms attrs=%s%n",
                    span.name(), span.traceId(),
                    span.parentSpanId() == null ? "-" : span.parentSpanId(),
                    span.durationNanos() / 1_000_000.0, span.attributes());
        };

        Tracer tracer = new Tracer(exporter, null);
        GlobalTracer.set(tracer);

        String result = new BusinessService().doOrder("A-1001");
        System.out.println("[agent] business result = " + result);

        boolean instrumented = spans.size() == 4
                && spans.stream().anyMatch(s -> "doOrder".equals(s.name()))
                && spans.stream().anyMatch(s -> "doCharge".equals(s.name()))
                && spans.stream().allMatch(s -> "byte-buddy-advice".equals(s.attributes().get("instrumentation")));
        boolean sameTrace = spans.stream().map(Span::traceId).distinct().count() == 1;
        System.out.println("[agent] instrumented=" + instrumented + " sameTrace=" + sameTrace
                + " spanCount=" + spans.size());
        if (!instrumented || !sameTrace) {
            throw new AssertionError("javaagent did not instrument BusinessService as expected");
        }
        System.out.println("=== AGENT DEMO PASSED ===");
    }
}
