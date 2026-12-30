package com.arzh.vexor.chronictick.ai;

import java.util.Objects;

/**
 * Whole-entity idle skip decision (spec sections 5.1-5.2). This is the one
 * optimization in this module that cannot be proven from inside the module,
 * so it is experimental and off by default in {@link AiConfig}.
 *
 * <p>Every input is a tri-state proof, not a boolean guess: the caller must
 * positively prove each area idle, and anything active <em>or unknown</em>
 * is {@link Proof#ACTIVE_OR_UNKNOWN}, which forces the full tick. Protected
 * mobs are never skipped. When in doubt, do the work.
 */
public final class EntityTickGate {

    public enum Proof {
        PROVEN_IDLE,
        ACTIVE_OR_UNKNOWN
    }

    public enum Decision {
        DO_WORK,
        SKIP_PROVEN_IDLE
    }

    /**
     * @param movement    no velocity, no pending knockback or teleport
     * @param status      no active timers, effects, fire, drowning, portal
     *                    cooldown, or despawn counting
     * @param interaction no player interaction and no AI target work pending
     * @param attachment  not riding, ridden, or leashed
     * @param environment not in fluid/fire and no block contact to resolve
     */
    public record Proofs(
            Proof movement, Proof status, Proof interaction, Proof attachment, Proof environment) {

        public Proofs {
            Objects.requireNonNull(movement, "movement");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(interaction, "interaction");
            Objects.requireNonNull(attachment, "attachment");
            Objects.requireNonNull(environment, "environment");
        }

        public static Proofs allUnknown() {
            return new Proofs(
                    Proof.ACTIVE_OR_UNKNOWN, Proof.ACTIVE_OR_UNKNOWN, Proof.ACTIVE_OR_UNKNOWN,
                    Proof.ACTIVE_OR_UNKNOWN, Proof.ACTIVE_OR_UNKNOWN);
        }

        public boolean allProvenIdle() {
            return movement == Proof.PROVEN_IDLE
                    && status == Proof.PROVEN_IDLE
                    && interaction == Proof.PROVEN_IDLE
                    && attachment == Proof.PROVEN_IDLE
                    && environment == Proof.PROVEN_IDLE;
        }
    }

    private EntityTickGate() {
    }

    public static Decision decide(AiConfig config, MobContext mob, Proofs proofs) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(mob, "mob");
        Objects.requireNonNull(proofs, "proofs");
        if (!config.canSkipIdleEntities() || mob.protectedFromAiSkip() || !proofs.allProvenIdle()) {
            return Decision.DO_WORK;
        }
        return Decision.SKIP_PROVEN_IDLE;
    }
}
