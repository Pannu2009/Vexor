package com.arzh.vexor.dynamicfix.world;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;

/**
 * Full thread dump. {@link ThreadInfo#toString()} truncates long traces, so
 * frames past the eighth are appended explicitly.
 */
public class ThreadDumper {

    private static final String TRUNCATION_TAIL = "\t...\n\n";
    private static final int FRAMES_SHOWN_BY_DEFAULT = 8;

    public static String obtainThreadDump() {
        ThreadInfo[] threads = ManagementFactory.getThreadMXBean().dumpAllThreads(true, true);
        StringBuilder dump = new StringBuilder("Thread Dump:\n");
        for (ThreadInfo thread : threads) {
            StackTraceElement[] frames = thread.getStackTrace();
            String summary = thread.toString();
            if (frames.length > FRAMES_SHOWN_BY_DEFAULT) {
                summary = summary.endsWith(TRUNCATION_TAIL)
                        ? summary.substring(0, summary.length() - TRUNCATION_TAIL.length())
                        : summary + "extended trace:\n";
            }
            dump.append(summary);
            for (int i = FRAMES_SHOWN_BY_DEFAULT; i < frames.length; i++) {
                dump.append("\tat ").append(frames[i]).append('\n');
            }
            dump.append('\n');
        }
        return dump.toString();
    }
}
