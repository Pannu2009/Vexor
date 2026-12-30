package com.arzh.vexor.leakseal.fixes;

import com.arzh.vexor.leakseal.util.HandleAccess;
import net.neoforged.bus.EventBus;
import net.neoforged.bus.ListenerList;
import net.neoforged.bus.LockHelper;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.util.Map;
import java.util.function.Supplier;

/**
 * When a server stops, listener lists on the game bus that are marked for
 * rebuild keep holding their old listener arrays, which can pin the stopped
 * server and its level. Forcing each flagged list to rebuild its cache at
 * shutdown drops those stale references.
 *
 * <p>Fail-open: if a loader internal moves and a handle cannot be
 * resolved, the fix disables itself with a warning instead of failing
 * class initialisation (and boot) with it.
 */
public final class ListenerCacheFix {

    private static final Logger LOGGER = LogManager.getLogger("Vexor-LeakSeal");

    private static final @Nullable VarHandle LISTENER_LISTS = handleOrNull(() ->
            HandleAccess.field(EventBus.class, "listenerLists", LockHelper.class, false));
    private static final @Nullable MethodHandle READ_MAP = handleOrNull(() ->
            HandleAccess.method(LockHelper.class, "getReadMap", MethodType.methodType(Map.class), false));
    private static final @Nullable VarHandle REBUILD_FLAG = handleOrNull(() ->
            HandleAccess.field(ListenerList.class, "rebuild", boolean.class, false));

    private static <T> @Nullable T handleOrNull(Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Throwable failure) {
            LOGGER.warn("Listener cache fix handle unavailable, "
                    + "fix disabled: {}", failure.toString());
            return null;
        }
    }

    public ListenerCacheFix() {
        var bus = NeoForge.EVENT_BUS;
        if (LISTENER_LISTS != null && READ_MAP != null
                && REBUILD_FLAG != null && bus instanceof EventBus) {
            bus.addListener(EventPriority.LOWEST, this::onServerStopped);
        }
    }

    @SuppressWarnings("unchecked")
    private void onServerStopped(ServerStoppedEvent event) {
        if (LISTENER_LISTS == null || READ_MAP == null
                || REBUILD_FLAG == null) {
            return;
        }
        try {
            Object locker = LISTENER_LISTS.get(NeoForge.EVENT_BUS);
            Map<Class<?>, ListenerList> lists = (Map<Class<?>, ListenerList>) READ_MAP.invoke(locker);
            for (ListenerList list : lists.values()) {
                if ((boolean) REBUILD_FLAG.get(list)) {
                    list.getListeners();
                }
            }
        } catch (Throwable failure) {
            LOGGER.error("Listener cache rebuild failed after server stop", failure);
        }
    }
}
