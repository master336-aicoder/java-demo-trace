package com.example.trace.demo;

import com.example.trace.core.Ids;
import com.example.trace.core.Scope;
import com.example.trace.core.Span;
import com.example.trace.core.SpanContext;
import com.example.trace.core.SpanKind;
import com.example.trace.core.Tracer;
import com.example.trace.export.Exporters;
import com.example.trace.propagation.B3Propagator;
import com.example.trace.propagation.Carrier;
import com.example.trace.propagation.Sw8Codec;
import com.example.trace.propagation.Sw8Context;
import com.example.trace.propagation.W3CPropagator;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Three propagation formats + a REAL cross-process HTTP call over TCP.
 * No HTTP library is used so that the header itself is visible end to end.
 */
public final class PropagationDemo {

    private static int passed;
    private static int total;

    private PropagationDemo() {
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
        SpanContext ctx = new SpanContext(Ids.nextTraceId(), Ids.nextSpanId(), true,
                "sw=order;vendor=a", null);

        System.out.println("=== 1. W3C Trace Context ===");
        Carrier w3c = Carrier.map();
        new W3CPropagator().inject(ctx, w3c);
        System.out.println("  traceparent = " + w3c.get("traceparent"));
        System.out.println("  tracestate  = " + w3c.get("tracestate"));
        check(new W3CPropagator().extract(w3c).equals(ctx), "W3C round-trip");
        check(new W3CPropagator().extract(w3c).traceState().contains("vendor=a"), "tracestate passthrough");
        check(new W3CPropagator().extract(Carrier.map()) == SpanContext.INVALID, "no header -> INVALID");
        Carrier zero = Carrier.map();
        zero.set("traceparent", "00-00000000000000000000000000000000-0000000000000000-01");
        check(!new W3CPropagator().extract(zero).isValid(), "all-zero ids rejected");
        Carrier future = Carrier.map();
        future.set("traceparent", "01-" + ctx.traceId() + "-" + ctx.spanId() + "-01-extra");
        check(new W3CPropagator().extract(future).isValid(), "future version with extra fields tolerated");
        Carrier notSampled = Carrier.map();
        new W3CPropagator().inject(ctx.withSampled(false), notSampled);
        check(notSampled.get("traceparent").endsWith("-00"), "trace-flags 00 when not sampled");
        check(!new W3CPropagator().extract(notSampled).sampled(), "extract keeps sampled=false");

        System.out.println("=== 2. Zipkin B3 ===");
        Carrier multi = Carrier.map();
        B3Propagator.multi().inject(ctx.withParentSpanId(Ids.nextSpanId()), multi);
        System.out.println("  B3 multi = " + multi.asMap());
        SpanContext multiBack = B3Propagator.multi().extract(multi);
        check(multiBack.traceId().equals(ctx.traceId()) && multiBack.spanId().equals(ctx.spanId()),
                "B3 multi round-trip");
        check(multiBack.parentSpanId() != null, "B3 carries X-B3-ParentSpanId");
        Carrier single = Carrier.map();
        B3Propagator.single().inject(ctx, single);
        System.out.println("  b3       = " + single.get("b3"));
        SpanContext b3SingleBack = B3Propagator.single().extract(single);
        check(b3SingleBack.traceId().equals(ctx.traceId())
                        && b3SingleBack.spanId().equals(ctx.spanId()) && b3SingleBack.sampled(),
                "B3 single round-trip (trace id + span id + sampling)");
        check(b3SingleBack.traceState().isEmpty(), "B3 has no tracestate field, vendor state is dropped");
        Carrier shortId = Carrier.map();
        shortId.set("X-B3-TraceId", "0123456789abcdef");
        shortId.set("X-B3-SpanId", ctx.spanId());
        shortId.set("X-B3-Sampled", "1");
        check("00000000000000000123456789abcdef".equals(B3Propagator.multi().extract(shortId).traceId()),
                "64-bit B3 trace id left-padded to 128 bits");
        Carrier debug = Carrier.map();
        debug.set("X-B3-TraceId", ctx.traceId());
        debug.set("X-B3-SpanId", ctx.spanId());
        debug.set("X-B3-Flags", "d");
        check(B3Propagator.multi().extract(debug).sampled(), "X-B3-Flags=d forces sampling");

        System.out.println("=== 3. SkyWalking sw8 (TraceSegment model) ===");
        Sw8Context sw = new Sw8Context(true, Ids.skyWalkingStyleId(), Ids.skyWalkingStyleId(), 3,
                "order-service", "order-service@10.0.0.1", "POST:/api/order", "10.0.0.2:3306");
        String header = Sw8Codec.serialize(sw);
        System.out.println("  sw8 = " + header);
        check(header.split("-", -1).length == 8, "sw8 has exactly 8 fields");
        Sw8Context swBack = Sw8Codec.deserialize(header);
        check(sw.traceId().equals(swBack.traceId()) && swBack.spanId() == 3
                && "POST:/api/order".equals(swBack.parentEndpoint()), "sw8 round-trip (segment + index)");
        SpanContext adapted = Sw8Codec.adaptToW3C(swBack);
        System.out.println("  lossy W3C bridge traceId = " + adapted.traceId());
        check(adapted.isValid() && adapted.traceState().contains("sw="),
                "SkyWalking segment id can be bridged into a W3C-shaped context");

        crossProcessHttp();

        System.out.println("=== PROPAGATION DEMO: " + passed + "/" + total + " checks passed ===");
        if (passed != total) {
            throw new AssertionError("propagation checks failed: " + (total - passed));
        }
    }

    private static void crossProcessHttp() throws Exception {
        System.out.println("=== 4. Cross-process propagation over real TCP ===");
        List<Span> serverSpans = new ArrayList<>();
        Tracer serverTracer = new Tracer(Exporters.inMemory(serverSpans), null);

        try (ServerSocket server = new ServerSocket(0)) {
            int port = server.getLocalPort();
            Thread worker = new Thread(() -> serveOne(server, serverTracer), "trace-server");
            worker.start();

            List<Span> clientSpans = new ArrayList<>();
            Tracer clientTracer = new Tracer(Exporters.inMemory(clientSpans), null);
            String body;
            try (Scope client = clientTracer.span("GET /step1", SpanKind.CLIENT)) {
                Carrier outbound = Carrier.map();
                new W3CPropagator().inject(client.span().context(), outbound);
                System.out.println("  client injects traceparent = " + outbound.get("traceparent"));

                try (Socket socket = new Socket("127.0.0.1", port)) {
                    StringBuilder request = new StringBuilder("GET /step2 HTTP/1.1\r\nHost: 127.0.0.1\r\n");
                    outbound.asMap().forEach((k, v) -> request.append(k).append(": ").append(v).append("\r\n"));
                    request.append("Connection: close\r\n\r\n");
                    OutputStream out = socket.getOutputStream();
                    out.write(request.toString().getBytes(StandardCharsets.UTF_8));
                    out.flush();

                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) {
                        // skip response headers
                    }
                    body = reader.readLine();
                }
            }
            worker.join(5000);

            System.out.println("  server response = " + body);
            check(clientSpans.size() == 1 && serverSpans.size() == 1, "exactly one span per process");
            Span c = clientSpans.get(0);
            Span s = serverSpans.get(0);
            System.out.println("  client traceId = " + c.traceId());
            System.out.println("  server traceId = " + s.traceId());
            check(c.traceId().equals(s.traceId()), "same trace id across process boundary");
            check(c.spanId().equals(s.parentSpanId()), "server parentSpanId == client spanId");
        }
    }

    private static void serveOne(ServerSocket server, Tracer tracer) {
        try (Socket socket = server.accept()) {
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            String line;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
                }
            }
            System.out.println("  server received headers = " + headers);
            Carrier inbound = Carrier.of(headers);
            SpanContext remote = new W3CPropagator().extract(inbound);
            check(remote.isValid(), "server extracted a valid remote parent");

            String traceId;
            try (Scope scope = tracer.span("GET /step2", remote, SpanKind.SERVER)) {
                traceId = scope.span().traceId();
                scope.span().setAttribute("net.peer", String.valueOf(socket.getRemoteSocketAddress()));
            }

            byte[] payload = ("traceId=" + traceId).getBytes(StandardCharsets.UTF_8);
            OutputStream out = socket.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Length: " + payload.length
                    + "\r\nContent-Type: text/plain\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(payload);
            out.flush();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
