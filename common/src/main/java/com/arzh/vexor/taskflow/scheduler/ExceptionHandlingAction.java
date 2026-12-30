package com.arzh.vexor.taskflow.scheduler;

/** Verdict for a failed status transaction. */
public enum ExceptionHandlingAction {
    /** Treat the step as done and keep advancing. */
    PROCEED,
    /** Flag the item broken and stop upward movement. */
    MARK_BROKEN
}
