package com.example.trace.export;

import com.example.trace.core.Span;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Small, dependency-free exporters used by the demos and tests. */
public final class Exporters {

    private Exporters() {
    }

    public static SpanExporter inMemory(List<Span> sink) {
        return new SpanExporter() {
            @Override
            public void export(Span span) {
                sink.add(span);
            }
        };
    }

    public static SpanExporter logging(String prefix) {
        return new SpanExporter() {
            @Override
            public void export(Span span) {
                System.out.printf("[%s] trace=%s span=%s parent=%s kind=%-8s name=%-24s %8.3fms status=%s attrs=%s%n",
                        prefix, span.traceId(), span.spanId(),
                        span.parentSpanId() == null ? "-" : span.parentSpanId(),
                        span.kind(), span.name(), span.durationNanos() / 1_000_000.0,
                        span.status(), span.attributes());
            }
        };
    }

    public static List<Span> collecting() {
        return new ArrayList<>();
    }

    /** NDJSON sink, one span per line - the shape most collectors accept. */
    public static SpanExporter jsonFile(Path path) {
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
            return new SpanExporter() {
                private final Object lock = new Object();

                @Override
                public void export(Span span) {
                    synchronized (lock) {
                        try {
                            writer.write(ExportFormats.ndjson(span));
                            writer.write('\n');
                            writer.flush();
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }
                }

                @Override
                public void close() {
                    synchronized (lock) {
                        try {
                            writer.close();
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }
                }
            };
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
