package com.arzh.vexor.client.render.extras;

import java.util.HashMap;
import java.util.Map;

/**
 * Toast (popup) admission: optional concurrency cap and duplicate
 * coalescing window. Defaults (cap 0, window 0) admit everything.
 */
public final class ToastQueuePolicy {
    public enum Admission { SHOW, COALESCE, DROP_FULL }
    private final ClientExtrasSettings settings;
    private final Map<String, Long> lastShownAt = new HashMap<>();

    public ToastQueuePolicy(ClientExtrasSettings settings) {
        this.settings = settings;
    }
    public Admission admit(String key, int currentlyShowing, long nowMillis) {
        if (!settings.extrasEnabled) return Admission.SHOW;
        if (settings.toastCoalesceMillis > 0) {
            Long last = lastShownAt.get(key);
            if (last != null && nowMillis - last < settings.toastCoalesceMillis)
                return Admission.COALESCE;
        }
        if (settings.toastConcurrencyCap > 0
                && currentlyShowing >= settings.toastConcurrencyCap)
            return Admission.DROP_FULL;
        lastShownAt.put(key, nowMillis);
        return Admission.SHOW;
    }
}
