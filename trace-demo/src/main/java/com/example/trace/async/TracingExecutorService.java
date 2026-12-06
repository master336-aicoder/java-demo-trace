package com.example.trace.async;

import com.example.trace.core.Tracer;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Context propagation across thread hand-offs - the single most common source
 * of broken traces in production.
 *
 * A ThreadLocal context does not follow a task into an executor, a
 * CompletableFuture, a Reactor scheduler or a Kafka listener. Every APM has
 * to wrap Runnable/Callable (SkyWalking: RunnableWrapper / CallableWrapper,
 * OpenTelemetry: Context.taskWrapping / executor instrumentation) so that the
 * snapshot is captured on the submitting thread and re-attached on the
 * executing thread, then removed when the task finishes.
 */
final class ContextRunnable implements Runnable {

    private final Tracer tracer;
    private final Tracer.ContextSnapshot snapshot;
    private final Runnable delegate;

    ContextRunnable(Tracer tracer, Tracer.ContextSnapshot snapshot, Runnable delegate) {
        this.tracer = tracer;
        this.snapshot = snapshot;
        this.delegate = delegate;
    }

    @Override
    public void run() {
        tracer.attach(snapshot);
        try {
            delegate.run();
        } finally {
            // Pool threads are reused: leaking an attached context here would
            // make the NEXT unrelated task a child of this trace.
            tracer.detach();
            tracer.clearThread();
        }
    }
}

final class ContextCallable<V> implements Callable<V> {

    private final Tracer tracer;
    private final Tracer.ContextSnapshot snapshot;
    private final Callable<V> delegate;

    ContextCallable(Tracer tracer, Tracer.ContextSnapshot snapshot, Callable<V> delegate) {
        this.tracer = tracer;
        this.snapshot = snapshot;
        this.delegate = delegate;
    }

    @Override
    public V call() throws Exception {
        tracer.attach(snapshot);
        try {
            return delegate.call();
        } finally {
            tracer.detach();
            tracer.clearThread();
        }
    }
}

public final class TracingExecutorService extends AbstractExecutorService {

    private final ExecutorService delegate;
    private final Tracer tracer;

    public TracingExecutorService(ExecutorService delegate, Tracer tracer) {
        this.delegate = delegate;
        this.tracer = tracer;
    }

    /** All submit()/invokeAll() paths in AbstractExecutorService funnel through execute(). */
    @Override
    public void execute(Runnable command) {
        delegate.execute(new ContextRunnable(tracer, tracer.capture(), command));
    }

    public static Runnable wrap(Tracer tracer, Runnable runnable) {
        return new ContextRunnable(tracer, tracer.capture(), runnable);
    }

    public static <V> Callable<V> wrap(Tracer tracer, Callable<V> callable) {
        return new ContextCallable<>(tracer, tracer.capture(), callable);
    }

    @Override
    public void shutdown() {
        delegate.shutdown();
    }

    @Override
    public List<Runnable> shutdownNow() {
        return delegate.shutdownNow();
    }

    @Override
    public boolean isShutdown() {
        return delegate.isShutdown();
    }

    @Override
    public boolean isTerminated() {
        return delegate.isTerminated();
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return delegate.awaitTermination(timeout, unit);
    }
}
