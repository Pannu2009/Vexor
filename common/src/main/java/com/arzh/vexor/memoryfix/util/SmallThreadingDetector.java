package com.arzh.vexor.memoryfix.util;

import com.arzh.vexor.memoryfix.ducks.SmallThreadDetectable;
import net.minecraft.util.ThreadingDetector;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

public final class SmallThreadingDetector {
    private SmallThreadingDetector() {
    }

    public static void acquire(SmallThreadDetectable obj, String name) {
        byte previous;
        synchronized (obj) {
            previous = obj.memoryfix$getState();
            if (previous == SmallThreadDetectable.UNLOCKED) {
                obj.memoryfix$setState(SmallThreadDetectable.LOCKED);
                return;
            }
            if (previous == SmallThreadDetectable.LOCKED) {
                CrashHandshake.begin(obj, name);
                obj.memoryfix$setState(SmallThreadDetectable.CRASHING);
            }
        }
        if (previous == SmallThreadDetectable.LOCKED) {
            throw CrashHandshake.join(obj, CrashHandshake.Role.SECOND_ACQUIRER);
        }
        CrashHandshake.bystander(obj);
    }

    public static void release(SmallThreadDetectable obj) {
        byte previous;
        synchronized (obj) {
            previous = obj.memoryfix$getState();
            if (previous == SmallThreadDetectable.LOCKED) {
                obj.memoryfix$setState(SmallThreadDetectable.UNLOCKED);
                return;
            }
        }
        if (previous == SmallThreadDetectable.CRASHING) {
            throw CrashHandshake.join(obj, CrashHandshake.Role.RELEASER);
        }
    }

    private static final class CrashHandshake {
        private static final Map<SmallThreadDetectable, CrashHandshake> ACTIVE = new IdentityHashMap<>();
        private static final long POLL_MILLIS = 10_000L;
        private static final long GIVE_UP_MILLIS = 60_000L;

        private final String name;
        private final SmallThreadDetectable owner;
        private Thread acquirer;
        private Thread releaser;
        private RuntimeException failure;

        private CrashHandshake(SmallThreadDetectable owner, String name) {
            this.owner = owner;
            this.name = name;
        }

        enum Role {
            SECOND_ACQUIRER, RELEASER, BYSTANDER
        }

        static void begin(SmallThreadDetectable owner, String name) {
            synchronized (ACTIVE) {
                ACTIVE.put(owner, new CrashHandshake(owner, name));
            }
        }

        private static CrashHandshake lookup(SmallThreadDetectable owner) {
            synchronized (ACTIVE) {
                return Objects.requireNonNull(ACTIVE.get(owner));
            }
        }

        static RuntimeException join(SmallThreadDetectable owner, Role role) {
            CrashHandshake handshake = lookup(owner);
            handshake.rendezvous(role);
            return handshake.failure;
        }

        static void bystander(SmallThreadDetectable owner) {
            CrashHandshake handshake = lookup(owner);
            handshake.rendezvous(Role.BYSTANDER);
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new RuntimeException("Bystander to crash of type " + handshake.name
                    + " on threads " + handshake.releaser + ", " + handshake.acquirer);
        }

        private synchronized void rendezvous(Role role) {
            if (role == Role.SECOND_ACQUIRER) {
                acquirer = Thread.currentThread();
            } else if (role == Role.RELEASER) {
                releaser = Thread.currentThread();
            }
            notifyAll();
            try {
                await(() -> acquirer != null && releaser != null);
                if (role == Role.SECOND_ACQUIRER) {
                    failure = ThreadingDetector.makeThreadingException(name, releaser);
                    notifyAll();
                } else if (role == Role.RELEASER) {
                    await(() -> failure != null);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        private synchronized void await(java.util.function.BooleanSupplier ready) throws InterruptedException {
            long deadline = System.currentTimeMillis() + GIVE_UP_MILLIS;
            while (!ready.getAsBoolean()) {
                if (System.currentTimeMillis() > deadline) {
                    throw new RuntimeException(
                            "Threading detector crash did not find other thread, missing release call?"
                                    + " Owner: " + owner + " (ID hash: " + System.identityHashCode(owner) + ")"
                                    + ", time: " + System.currentTimeMillis());
                }
                wait(POLL_MILLIS);
            }
        }
    }
}
