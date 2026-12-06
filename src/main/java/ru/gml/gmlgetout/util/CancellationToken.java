package ru.gml.gmlgetout.util;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/** Lightweight cooperative cancellation token shared by async API and download tasks. */
public final class CancellationToken {
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    public boolean isCancelled() {
        return cancelled.get();
    }

    public void cancel() {
        if (cancelled.compareAndSet(false, true)) {
            for (Runnable listener : listeners) {
                try {
                    listener.run();
                } catch (RuntimeException ignored) {
                    // Cancellation listeners must never break the cancellation itself.
                }
            }
            listeners.clear();
        }
    }

    public void throwIfCancelled() {
        if (isCancelled()) {
            throw new CancellationException("Operation cancelled");
        }
    }

    public void onCancel(Runnable listener) {
        if (listener == null) {
            return;
        }
        if (cancelled.get()) {
            listener.run();
        } else {
            listeners.add(listener);
            if (cancelled.get() && listeners.remove(listener)) {
                listener.run();
            }
        }
    }

    public static CancellationToken none() {
        return new CancellationToken();
    }
}
