package com.arzh.vexor.lightforge.common.thread;

import com.arzh.vexor.lightforge.common.util.CoordinateUtils;
import com.arzh.vexor.taskflow.executor.LockToken;

import java.util.ArrayList;
import java.util.List;

public final class SchedulingUtil {

    private SchedulingUtil() {
    }

    public static boolean isExternallyManaged() {
        return Boolean.getBoolean("lightforge.externally_managed");
    }

    public static void scheduleTask(int ownerTag, Runnable task, int x, int z, int radius) {
        if (!GlobalExecutors.ENABLED) {
            task.run();
            return;
        }
        List<LockToken> tokens = new ArrayList<>((2 * radius + 1) * (2 * radius + 1));
        for (int dz = -radius; dz <= radius; ++dz) {
            for (int dx = -radius; dx <= radius; ++dx) {
                tokens.add(new LockTokenImpl(ownerTag, CoordinateUtils.getChunkKey(x + dx, z + dz)));
            }
        }
        int priority = 0;
        GlobalExecutors.prioritizedScheduler.schedule(
                new SimpleTask(task, tokens.toArray(new LockToken[0]), priority), priority);
    }
}
