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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.util.Map;

/**
 * When a server stops, listener lists on the game bus that are marked for
 * rebuild keep holding their old listener arrays, which can pin the stopped
 * server and its level. Forcing each flagged list to rebuild its cache at
 * shutdown drops those stale references.
 */
public final class ListenerCacheFix {

    private static final Logger LOGGER = LogManager.getLogger("Vexor-LeakSeal");

    private static final VarHandle LISTENER_LISTS =
            HandleAccess.field(EventBus.class, "listenerLists", LockHelper.class, false);
    private static final MethodHandle READ_MAP =
            HandleAccess.method(LockHelper.class, "getReadMap", MethodType.methodType(Map.class), false);
    private static final VarHandle REBUILD_FLAG =
            HandleAccess.field(ListenerList.class, "rebuild", boolean.class, false);

    public ListenerCacheFix() {
        var bus = NeoForge.EVENT_BUS;
        if (bus instanceof EventBus) {
            bus.addListener(EventPriority.LOWEST, this::onServerStopped);
        }
    }

    @SuppressWarnings("unchecked")
    private void onServerStopped(ServerStoppedEvent event) {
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
