package com.example.trace.agent;

import com.example.trace.core.GlobalTracer;
import com.example.trace.core.Span;
import com.example.trace.core.SpanKind;
import com.example.trace.core.Tracer;
import net.bytebuddy.asm.Advice;

/**
 * Advice that Byte Buddy INLINES into every matched method. This is the key
 * difference between a javaagent and an SDK: the application source contains
 * no tracing calls at all; the JVM rewrites the method bodies at class load.
 *
 * enter() runs before the original body, exit() runs after it (also on an
 * exception). Advice code must not allocate unnecessarily and must never let
 * an exception escape into the application.
 */
public final class MethodAdvice {

    private MethodAdvice() {
    }

    @Advice.OnMethodEnter
    public static long enter(@Advice.Origin("#m") String methodName) {
        Tracer tracer = GlobalTracer.get();
        if (tracer == null) {
            return -1L;
        }
        Span span = tracer.startSpan(methodName, SpanKind.INTERNAL);
        span.setAttribute("instrumentation", "byte-buddy-advice");
        return System.nanoTime();
    }

    @Advice.OnMethodExit(onThrowable = Throwable.class)
    public static void exit(@Advice.Enter long marker, @Advice.Thrown Throwable error) {
        if (marker < 0L) {
            return;
        }
        Tracer tracer = GlobalTracer.get();
        if (tracer == null) {
            return;
        }
        Span span = tracer.current();
        if (span == null) {
            return;
        }
        if (error != null) {
            span.setStatus("ERROR").addEvent("exception:" + error.getClass().getSimpleName());
        }
        span.end();
    }
}
