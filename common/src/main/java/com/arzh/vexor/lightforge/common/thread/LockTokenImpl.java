package com.arzh.vexor.lightforge.common.thread;

import com.arzh.vexor.taskflow.executor.LockToken;

public record LockTokenImpl(int ownerTag, long pos) implements LockToken {
}
