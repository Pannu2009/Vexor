package com.arzh.vexor.swiftdraw.api;

/** Typed config lookup by key; unknown keys return the supplied default. */
public interface ConfigAccess {

    boolean getBoolean(String key, boolean defaultValue);

    int getInt(String key, int defaultValue);

    long getLong(String key, long defaultValue);

    String getString(String key, String defaultValue);
}
