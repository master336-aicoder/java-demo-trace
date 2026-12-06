package com.example.trace.demo;

import com.example.trace.async.TracingExecutorService;
import com.example.trace.core.Ids;
import com.example.trace.core.Scope;
import com.example.trace.core.Span;
import com.example.trace.core.SpanContext;
import com.example.trace.core.Tracer;
import com.example.trace.export.ExportFormats;
import com.example.trace.export.Exporters;
import com.example.trace.export.SpanExporter;
import com.example.trace.propagation.B3Propagator;
import com.example.trace.propagation.Carrier;
import com.example.trace.propagation.Sw8Codec;
import com.example.trace.propagation.Sw8Context;
import com.example.trace.propagation.W3CPropagator;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Dependency-free assertion suite. Uses plain main() instead of JUnit so the
 * whole project can be compiled and run with a bare JDK (no Maven needed).
 */
public final class TestRunner {

    private static int passed;
    private static int total;

    private TestRunner() {
    }

    private static void check(boolean condition, String label) {
        total++;
        if (condition) {
            passed++;
            System.out.println("  PASS  " + label);
        } else {
            System.out.println("  FAIL  " + label);
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("========== A. Identity ==========");
        check(Ids.isHex(Ids.nextTraceId(), 32), "W3C trace id is 32 lowercase hex chars");
        check(Ids.isHex(Ids.nextSpanId(), 16), "W3C span id is 16 lowercase hex chars");
        String swId = Ids.skyWalkingStyleId();
        check(swId.split("\\.").length == 3 && swId.contains("("), "SkyWalking id has 3 structured parts");
        check(Ids.sha256Hex16("abc").length() == 32, "sha256Hex16 produces a W3C-shaped id");
        check(!Ids.isAllZero(Ids.nextTraceId()), "generated id is not all zero");

        System.out.println("========== B. SpanContext ==========");
        SpanContext ctx = new SpanContext(Ids.nextTraceId(), Ids.nextSpanId(), true, "vendor=x", null);
        check(ctx.isValid(), "valid context");
        check(!SpanContext.INVALID.isValid(), "INVALID context rejected");
        check(ctx.withSampled(false).equals(ctx.withSampled(false)), "withSampled is value-based");
        check(!ctx.withSampled(false).equals(ctx), "sampling flag participates in equality");

        System.out.println("========== C. W3C propagator ==========");
        Carrier w = Carrier.map();
        new W3CPropagator().inject(ctx, w);
        check(w.get("traceparent").startsWith("00-"), "traceparent version 00");
        check(w.get("traceparent").endsWith("-01"), "sampled -> flags 01");
        check(new W3CPropagator().extract(w).equals(ctx), "W3C round-trip");
        check(new W3CPropagator().extract(w).traceState().contains("vendor=x"), "tracestate passthrough");
        Carrier lower = Carrier.map();
        lower.set("TRACEPARENT", w.get("traceparent"));
        check(new W3CPropagator().extract(lower).isValid(), "header name is case-insensitive");
        Carrier malformed = Carrier.map();
        malformed.set("traceparent", "00-nothex-0000000000000001-01");
        check(!new W3CPropagator().extract(malformed).isValid(), "malformed traceparent rejected");

        System.out.println("========== D. B3 propagator ==========");
        Carrier multi = Carrier.map();
        B3Propagator.multi().inject(ctx.withParentSpanId(Ids.nextSpanId()), multi);
        check(multi.get("X-B3-TraceId").equals(ctx.traceId()), "B3 multi X-B3-TraceId");
        check(B3Propagator.multi().extract(multi).parentSpanId() != null, "B3 multi parent id");
        Carrier single = Carrier.map();
        B3Propagator.single().inject(ctx, single);
        check(single.get("b3").split("-").length == 3, "b3 single has 3 fields without parent");
        SpanContext b3Back = B3Propagator.single().extract(single);
        check(b3Back.traceId().equals(ctx.traceId()) && b3Back.spanId().equals(ctx.spanId())
                        && b3Back.sampled() == ctx.sampled(),
                "B3 single round-trip (trace id + span id + sampling)");
        check(b3Back.traceState().isEmpty(),
                "B3 has no tracestate: vendor state is lost (real product difference)");
        Carrier shortId = Carrier.map();
        shortId.set("X-B3-TraceId", "0123456789abcdef");
        shortId.set("X-B3-SpanId", ctx.spanId());
        shortId.set("X-B3-Sampled", "1");
        check("00000000000000000123456789abcdef".equals(B3Propagator.multi().extract(shortId).traceId()),
                "64-bit B3 id padded to 128 bits");

        System.out.println("========== E. SkyWalking sw8 ==========");
        Sw8Context sw = new Sw8Context(true, Ids.skyWalkingStyleId(), Ids.skyWalkingStyleId(), 7,
                "gateway", "gateway@10.0.0.1", "GET:/api", "10.0.0.2:8080");
        String header = Sw8Codec.serialize(sw);
        check(header.split("-", -1).length == 8, "sw8 has 8 dash-separated fields");
        check(header.startsWith("1-"), "sw8 sample flag is 1");
        Sw8Context back = Sw8Codec.deserialize(header);
        check(back.traceSegmentId().equals(sw.traceSegmentId()) && back.spanId() == 7,
                "sw8 round-trip keeps segment id and span index");
        check(back.parentEndpoint().equals("GET:/api"), "sw8 carries endpoint for topology");
        check(Sw8Codec.adaptToW3C(back).isValid(), "lossy bridge yields a valid W3C context");

        System.out.println("========== F. Tracer / scope / sampling ==========");
        List<Span> spans = new ArrayList<>();
        Tracer tracer = new Tracer(Exporters.inMemory(spans), null);
        String rootId;
        String traceId;
        try (Scope root = tracer.span("root")) {
            rootId = root.span().spanId();
            traceId = root.span().traceId();
            try (Scope child = tracer.span("child")) {
                check(child.span().parentSpanId().equals(rootId), "child parentSpanId == root spanId");
                check(child.span().traceId().equals(traceId), "child inherits traceId");
                check(tracer.current() == child.span(), "current() is the child inside the scope");
            }
            check(tracer.current() == root.span(), "closing scope restores the parent");
        }
        check(spans.size() == 2, "both spans exported");
        check(spans.stream().allMatch(Span::isEnded), "all spans ended");
        check(tracer.current() == null, "thread context is empty after root ends");

        List<Span> unsampled = new ArrayList<>();
        Tracer off = new Tracer(Exporters.inMemory(unsampled), (id, name) -> false);
        try (Scope root = off.span("root")) {
            try (Scope child = off.span("child")) {
                check(!child.span().sampled(), "child inherits head-based sampling decision");
            }
        }
        check(unsampled.stream().noneMatch(Span::sampled), "sampling decision stays consistent in a trace");

        System.out.println("========== G. Async context ==========");
        List<Span> asyncSpans = new ArrayList<>();
        Tracer async = new Tracer(Exporters.inMemory(asyncSpans), null);
        String asyncRootId;
        try (Scope root = async.span("async-root")) {
            asyncRootId = root.span().spanId();
            ExecutorService pool = new TracingExecutorService(Executors.newSingleThreadExecutor(), async);
            Future<String> f = pool.submit(() -> {
                try (Scope child = async.span("pool.task")) {
                    return child.span().parentSpanId();
                }
            });
            check(asyncRootId.equals(f.get()), "executor task inherits parent on a different thread");
            pool.shutdown();
            check(async.current() == root.span(), "pool cleanup did not corrupt the caller thread");
        }
        check(asyncSpans.stream().map(Span::traceId).distinct().count() == 1, "async spans share one trace");

        System.out.println("========== H. Exporters / wire formats ==========");
        Path file = Paths.get("build", "test-spans.ndjson");
        SpanExporter fileExporter = Exporters.jsonFile(file);
        Tracer fileTracer = new Tracer(fileExporter, null);
        try (Scope s = fileTracer.span("json.test")) {
            s.span().setAttribute("k", "v").addEvent("hello");
        }
        fileExporter.close();
        String ndjson = Files.readString(file, StandardCharsets.UTF_8);
        check(ndjson.contains("\"name\":\"json.test\""), "NDJSON sink wrote the span name");
        check(ndjson.contains("\"events\":[\"hello\"]"), "NDJSON sink wrote the event");

        String otlp = ExportFormats.otlpJson(spans);
        String zipkin = ExportFormats.zipkinJson(spans);
        String swSegments = ExportFormats.skyWalkingSegmentsJson(spans);
        check(otlp.contains("\"resourceSpans\"") && otlp.contains("\"scopeSpans\""), "OTLP nests resource/scope/span");
        check(zipkin.trim().startsWith("[") && zipkin.contains("localEndpoint"), "Zipkin is a flat span array");
        check(swSegments.contains("traceSegmentId") && swSegments.contains("spanType"),
                "SkyWalking exports segments with integer span ids");

        System.out.println("========== RESULT ==========");
        System.out.println("  " + passed + "/" + total + " assertions passed");
        if (passed != total) {
            throw new AssertionError("TestRunner failed: " + (total - passed) + " assertion(s)");
        }
        System.out.println("=== ALL TESTS PASSED ===");
    }
}
