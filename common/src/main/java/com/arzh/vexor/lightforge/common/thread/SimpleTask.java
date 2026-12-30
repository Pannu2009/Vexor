package com.arzh.vexor.lightforge.common.thread;

import com.arzh.vexor.taskflow.executor.LockToken;
import com.arzh.vexor.taskflow.executor.Task;

import java.util.Objects;

public final class SimpleTask extends Task {

    private final Runnable body;
    private final LockToken[] tokens;
    private final int taskPriority;

    public SimpleTask(Runnable body, LockToken[] tokens, int taskPriority) {
        this.body = Objects.requireNonNull(body, "body");
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.taskPriority = taskPriority;
    }

    @Override
    public void run(Runnable releaseLocks) {
        try {
            this.body.run();
        } finally {
            releaseLocks.run();
        }
    }

    @Override
    public void propagateException(Throwable t) {
        if (t instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (t instanceof Error error) {
            throw error;
        }
        throw new RuntimeException(t);
    }

    @Override
    public LockToken[] lockTokens() {
        return this.tokens;
    }

    public int priority() {
        return this.taskPriority;
    }
}
