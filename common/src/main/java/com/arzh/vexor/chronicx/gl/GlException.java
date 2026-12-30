package com.arzh.vexor.chronicx.gl;

/** A GL operation failed in a way the caller must not silently continue past. */
public class GlException extends RuntimeException {
    public GlException(String message) { super(message); }

    /** Shader compile or program link failure; carries the driver info log verbatim. */
    public static final class Shader extends GlException {
        private final String stage;
        private final String infoLog;
        public Shader(String stage, String infoLog) {
            super(stage + " failed:\n" + (infoLog == null ? "(no driver log)" : infoLog));
            this.stage = stage;
            this.infoLog = infoLog == null ? "" : infoLog;
        }
        public String stage() { return stage; }
        public String infoLog() { return infoLog; }
    }
}
