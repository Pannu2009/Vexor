package com.arzh.vexor.mindtrim;

import java.util.List;

import org.apache.commons.lang3.tuple.Pair;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;

/**
 * MindTrim settings, stored in vexor-ai.toml. Section paths, keys and
 * defaults are stable so existing config files keep working.
 */
public final class MindTrimConfig {

    /** The six removable goals shared by cow, chicken, pig and sheep. */
    public record AnimalToggles(
            BooleanValue removeFloat,
            BooleanValue removePanic,
            BooleanValue removeBreed,
            BooleanValue removeTempt,
            BooleanValue removeFollowParent,
            BooleanValue removeStroll) {
    }

    /**
     * A toggle plus a mob-id filter. With isAllowlist set, the setting
     * applies only to ids in the list; without it, the list is a denylist
     * and the setting applies to everything else.
     */
    public record FilteredToggle(
            BooleanValue enabled,
            BooleanValue isAllowlist,
            ConfigValue<List<? extends String>> filterList) {

        public boolean appliesTo(String entityTypeId) {
            boolean listed = filterList.get().contains(entityTypeId);
            return isAllowlist.get() ? listed : !listed;
        }
    }

    public static final MindTrimConfig VALUES;
    public static final ModConfigSpec SPEC;

    public final BooleanValue allowRemoveCalls;
    public final BooleanValue enableCallBubbling;

    public final FilteredToggle removeLookGoal;
    public final FilteredToggle removeLookRandom;
    public final FilteredToggle replaceLookController;

    public final BooleanValue removeFishSwim;
    public final BooleanValue removeFishPanic;
    public final BooleanValue removeFishAvoidPlayer;
    public final BooleanValue removeFishFollowLeader;
    public final BooleanValue removeFishPuff;

    public final BooleanValue removeSquidFlee;
    public final BooleanValue removeSquidRandomMove;

    public final AnimalToggles cow;
    public final AnimalToggles chicken;
    public final AnimalToggles pig;
    public final AnimalToggles sheep;
    public final BooleanValue removeSheepEatBlock;

    static {
        Pair<MindTrimConfig, ModConfigSpec> pair =
                new ModConfigSpec.Builder().configure(MindTrimConfig::new);
        VALUES = pair.getLeft();
        SPEC = pair.getRight();
    }

    private MindTrimConfig(ModConfigSpec.Builder builder) {
        builder.comment("Mob AI trimming settings").push("entity");

        builder.comment("General switches").push("general");
        allowRemoveCalls = builder
                .comment("Master switch: when off, no AI goals are removed from any mob.")
                .define("allow_remove_calls", true);
        enableCallBubbling = builder
                .comment("Kept for config compatibility; currently has no effect.")
                .define("enable_call_bubbling", true);
        builder.pop();

        builder.comment("Settings for every mob").push("mob");
        removeLookGoal = filtered(builder, "remove_look_goal", false,
                "Drop the goal that turns a mob's head toward players or its attack target.");
        removeLookRandom = filtered(builder, "remove_look_random", false,
                "Drop the goal that makes an idle mob glance around at random.");
        replaceLookController = filtered(builder, "replace_look_controller", true,
                "Swap the vanilla head-turning controller for a cheaper table-driven one. "
                        + "Mobs whose controller comes from another mod are left alone.");
        builder.pop();

        builder.comment("Fish").push("fish");
        removeFishSwim = toggle(builder, "remove_swim",
                "Drop the fish's random swimming goal; fish mostly stay put.");
        removeFishPanic = toggle(builder, "remove_panic",
                "Drop the fish's panic goal; fish no longer dart away when hurt.");
        removeFishAvoidPlayer = toggle(builder, "remove_avoid_player",
                "Drop the fish's goal of avoiding nearby players.");
        removeFishFollowLeader = toggle(builder, "remove_follow_leader",
                "Drop the fish's school-following goal.");
        removeFishPuff = toggle(builder, "remove_puff",
                "Intended to drop the pufferfish puff-up goal; see the spec's preserved quirks.");
        builder.pop();

        builder.comment("Squid").push("squid");
        removeSquidFlee = toggle(builder, "remove_flee",
                "Intended to drop the squid's flee goal; see the spec's preserved quirks.");
        removeSquidRandomMove = toggle(builder, "remove_random_move",
                "Drop the squid's random swimming goal.");
        builder.pop();

        cow = animal(builder, "cow", "cows");
        chicken = animal(builder, "chicken", "chickens");
        pig = animal(builder, "pig", "pigs");

        // Sheep section stays open so remove_eat_block lands inside it.
        sheep = animalSection(builder, "sheep", "sheep");
        removeSheepEatBlock = toggle(builder, "remove_eat_block",
                "Drop the sheep's grass-eating goal; wool then never regrows.");
        builder.pop();

        builder.pop();
    }

    private static BooleanValue toggle(ModConfigSpec.Builder builder, String key, String comment) {
        return builder.comment(comment).define(key, false);
    }

    private static FilteredToggle filtered(
            ModConfigSpec.Builder builder, String key, boolean defaultValue, String comment) {
        builder.push(key);
        FilteredToggle value = new FilteredToggle(
                builder.comment(comment).define(key, defaultValue),
                builder.comment("True: the setting applies only to mobs in filter_list. "
                                + "False: it applies to every mob except those listed.")
                        .define("is_allowlist", false),
                builder.comment("Entity type ids, for example minecraft:cow.")
                        .defineList("filter_list", List.of(), entry -> entry instanceof String));
        builder.pop();
        return value;
    }

    private static AnimalToggles animal(ModConfigSpec.Builder builder, String singular, String plural) {
        AnimalToggles toggles = animalSection(builder, singular, plural);
        builder.pop();
        return toggles;
    }

    /** Pushes the animal's section and defines its six toggles; caller pops. */
    private static AnimalToggles animalSection(
            ModConfigSpec.Builder builder, String singular, String plural) {
        builder.push(singular);
        return new AnimalToggles(
                toggle(builder, "remove_float",
                        "Drop the " + singular + "'s float goal; " + plural + " stop swimming up."),
                toggle(builder, "remove_panic",
                        "Drop the " + singular + "'s panic goal; " + plural
                                + " stop running around when hurt or on fire."),
                toggle(builder, "remove_breed",
                        "Drop the " + singular + "'s breeding goal."),
                toggle(builder, "remove_tempt",
                        "Drop the " + singular + "'s tempt goal; " + plural
                                + " ignore held food."),
                toggle(builder, "remove_follow_parent",
                        "Drop the baby " + singular + "'s follow-parent goal."),
                toggle(builder, "remove_stroll",
                        "Drop the " + singular + "'s random stroll goal; " + plural
                                + " stop wandering."));
    }
}
