package com.arzh.vexor.mindtrim;

import java.util.ArrayList;
import java.util.List;

import com.arzh.vexor.mindtrim.MindTrimConfig.AnimalToggles;
import com.arzh.vexor.mindtrim.MindTrimConfig.FilteredToggle;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowFlockLeaderGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.Squid;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Applies the config to each mob as it joins a level: removes the goals the
 * rule table selects, then swaps in the table-driven look controller where
 * allowed. Runs on every join; both steps are idempotent.
 */
public final class GoalTrimmer {

    /**
     * One removal rule. A goal is removed when the mob is an instance of
     * species (null species means any mob), the goal is an instance of
     * goalType, the toggle is on, and the optional id filter applies.
     */
    private record Rule(
            Class<? extends Mob> species,
            Class<? extends Goal> goalType,
            BooleanValue toggle,
            FilteredToggle filter) {

        boolean matches(Mob mob, Goal goal, String entityTypeId) {
            return (species == null || species.isInstance(mob))
                    && goalType.isInstance(goal)
                    && toggle.get()
                    && (filter == null || filter.appliesTo(entityTypeId));
        }
    }

    private static final List<Rule> RULES = buildRules();

    private GoalTrimmer() {
    }

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Mob mob) {
            MindTrimConfig config = MindTrimConfig.VALUES;
            if (config.allowRemoveCalls.get()) {
                removeSelectedGoals(mob);
            }
            swapLookControl(mob, config);
        }
    }

    private static void removeSelectedGoals(Mob mob) {
        String entityTypeId = null;
        List<Goal> doomed = new ArrayList<>();
        for (WrappedGoal wrapped : mob.goalSelector.availableGoals) {
            Goal goal = wrapped.getGoal();
            for (Rule rule : RULES) {
                if (rule.filter() != null && entityTypeId == null) {
                    entityTypeId = entityTypeId(mob);
                }
                if (rule.matches(mob, goal, entityTypeId)) {
                    doomed.add(goal);
                    break;
                }
            }
        }
        for (Goal goal : doomed) {
            mob.goalSelector.removeGoal(goal);
        }
    }

    private static void swapLookControl(Mob mob, MindTrimConfig config) {
        FilteredToggle setting = config.replaceLookController;
        LookControl current = mob.getLookControl();
        boolean vanillaOrAbsent = current == null || current.getClass() == LookControl.class;
        if (!setting.enabled().get() || !vanillaOrAbsent
                || !setting.appliesTo(entityTypeId(mob))) {
            return;
        }
        TrimmedLookControl replacement = new TrimmedLookControl(mob);
        mob.lookControl = replacement;
        if (current != null) {
            replacement.adoptStateFrom(current);
        }
    }

    private static String entityTypeId(Mob mob) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
    }

    private static List<Rule> buildRules() {
        MindTrimConfig config = MindTrimConfig.VALUES;
        List<Rule> rules = new ArrayList<>();

        rules.add(filtered(null, LookAtPlayerGoal.class, config.removeLookGoal));
        rules.add(filtered(null, RandomLookAroundGoal.class, config.removeLookRandom));

        rules.add(plain(AbstractFish.class, RandomSwimmingGoal.class, config.removeFishSwim));
        rules.add(plain(AbstractFish.class, AvoidEntityGoal.class, config.removeFishAvoidPlayer));
        rules.add(plain(AbstractFish.class, PanicGoal.class, config.removeFishPanic));
        rules.add(plain(AbstractFish.class, FollowFlockLeaderGoal.class, config.removeFishFollowLeader));
        // Preserved quirk: the puff goal follows the follow-leader toggle,
        // and fish.remove_puff has no effect. See mindtrim-SPEC.md section 6.
        rules.add(plain(AbstractFish.class, Pufferfish.PufferfishPuffGoal.class, config.removeFishFollowLeader));

        rules.add(plain(Squid.class, Squid.SquidRandomMovementGoal.class, config.removeSquidRandomMove));
        // Preserved quirk: the flee goal follows the random-move toggle,
        // and squid.remove_flee has no effect. See mindtrim-SPEC.md section 6.
        rules.add(plain(Squid.class, Squid.SquidFleeGoal.class, config.removeSquidRandomMove));

        addAnimalRules(rules, Cow.class, config.cow);
        addAnimalRules(rules, Chicken.class, config.chicken);
        addAnimalRules(rules, Pig.class, config.pig);
        addAnimalRules(rules, Sheep.class, config.sheep);
        rules.add(plain(Sheep.class, EatBlockGoal.class, config.removeSheepEatBlock));

        return List.copyOf(rules);
    }

    private static void addAnimalRules(
            List<Rule> rules, Class<? extends Mob> species, AnimalToggles toggles) {
        rules.add(plain(species, FloatGoal.class, toggles.removeFloat()));
        rules.add(plain(species, PanicGoal.class, toggles.removePanic()));
        rules.add(plain(species, BreedGoal.class, toggles.removeBreed()));
        rules.add(plain(species, TemptGoal.class, toggles.removeTempt()));
        rules.add(plain(species, FollowParentGoal.class, toggles.removeFollowParent()));
        rules.add(plain(species, WaterAvoidingRandomStrollGoal.class, toggles.removeStroll()));
    }

    private static Rule plain(
            Class<? extends Mob> species, Class<? extends Goal> goalType, BooleanValue toggle) {
        return new Rule(species, goalType, toggle, null);
    }

    private static Rule filtered(
            Class<? extends Mob> species, Class<? extends Goal> goalType, FilteredToggle setting) {
        return new Rule(species, goalType, setting.enabled(), setting);
    }
}
