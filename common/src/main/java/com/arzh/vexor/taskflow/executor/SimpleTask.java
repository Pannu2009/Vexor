package com.arzh.vexor.taskflow.executor;

import java.util.Objects;

/** A {@link Task} wrapping a plain {@link Runnable}, holding no locks. */
public class SimpleTask extends Task {

    private static final LockToken[] NO_TOKENS = new LockToken[0];

    private final Runnable wrapped;

    public SimpleTask(Runnable wrapped) {
        this.wrapped = Objects.requireNonNull(wrapped, "wrapped");
    }

    @Override
    public void run(Runnable releaseLocks) {
        try {
            this.wrapped.run();
        } finally {
            releaseLocks.run();
        }
    }

    @Override
    public void propagateException(Throwable t) {
        t.printStackTrace();
    }

    @Override
    public LockToken[] lockTokens() {
        return NO_TOKENS;
    }
}
