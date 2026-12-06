package com.example.trace.demo;

import com.example.trace.core.Scope;
import com.example.trace.core.Span;
import com.example.trace.core.SpanKind;
import com.example.trace.core.Tracer;
import com.example.trace.export.ExportFormats;
import com.example.trace.export.Exporters;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * The same three spans, serialized into three product-specific wire formats.
 * Comparing the files in build/formats/ is the fastest way to understand why
 * "all tracing systems look alike" is only true at the UI level.
 */
public final class ProductCompareDemo {

    private ProductCompareDemo() {
    }

    public static void main(String[] args) throws Exception {
        List<Span> spans = new ArrayList<>();
        Tracer tracer = new Tracer(Exporters.inMemory(spans), null);
        try (Scope root = tracer.span("POST /api/order", null, SpanKind.SERVER)) {
            root.span().setAttribute("http.method", "POST").setAttribute("http.route", "/api/order");
            try (Scope db = tracer.span("SELECT t_order", null, SpanKind.CLIENT)) {
                db.span().setAttribute("db.system", "mysql");
            }
        }

        String otlp = ExportFormats.otlpJson(spans);
        String zipkin = ExportFormats.zipkinJson(spans);
        String sw = ExportFormats.skyWalkingSegmentsJson(spans);

        Path dir = Paths.get("build", "formats");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("otlp.json"), otlp, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("zipkin-v2.json"), zipkin, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("skywalking-segments.json"), sw, StandardCharsets.UTF_8);

        System.out.println("spans in trace = " + spans.size() + ", single traceId = "
                + (spans.stream().map(Span::traceId).distinct().count() == 1));
        print("OTLP/JSON", otlp);
        print("Zipkin v2 JSON", zipkin);
        print("SkyWalking segment JSON", sw);

        boolean ok = otlp.contains("\"resourceSpans\"") && otlp.contains("service.name")
                && zipkin.trim().startsWith("[") && zipkin.contains("localEndpoint")
                && sw.contains("traceSegmentId") && sw.contains("spanType");
        System.out.println("format assertions = " + ok);
        if (!ok) {
            throw new AssertionError("one of the export formats is malformed");
        }
        System.out.println("=== PRODUCT FORMAT DEMO PASSED ===");
    }

    private static void print(String label, String json) {
        String preview = json.length() > 220 ? json.substring(0, 220) + "..." : json;
        System.out.println("--- " + label + " (" + json.getBytes(StandardCharsets.UTF_8).length + " bytes) ---");
        System.out.println("    " + preview);
    }
}
