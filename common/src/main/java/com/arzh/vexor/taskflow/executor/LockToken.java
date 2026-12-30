package com.arzh.vexor.taskflow.executor;

/**
 * Marker for a mutual-exclusion domain. While a task holding a token is
 * running, no other task holding an equal token may start. Equality is
 * the token's own {@code equals}/{@code hashCode}, so records make good
 * tokens.
 */
public interface LockToken {
}
