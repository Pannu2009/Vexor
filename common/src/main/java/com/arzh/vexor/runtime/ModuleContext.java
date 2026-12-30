package com.arzh.vexor.runtime;

import com.arzh.vexor.workload.TaskScheduler;

/** What a module gets at init: the runtime, shared scheduler, and logger. */
public record ModuleContext(String moduleId, VexorRuntime runtime,
                            TaskScheduler scheduler, RuntimeLogger logger) {

    public void info(String message) { logger.info(moduleId, message); }

    public void warn(String message) { logger.warn(moduleId, message); }

    public void error(String message) { logger.error(moduleId, message); }
}
