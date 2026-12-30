/**
 * TaskFlow: a prioritized, lock-aware task executor plus a
 * status-advancing item scheduler for background work.
 *
 * <p>The {@code executor} subpackage runs tasks on a worker pool where
 * equal lock tokens are mutually exclusive. The {@code scheduler}
 * subpackage moves keyed items up and down an ordered status ladder
 * according to ticketed interest and declared dependencies.
 */
package com.arzh.vexor.taskflow;
