package com.arzh.vexor.orbmerge.helper;

import java.util.Map;

/**
 * Mixed into ExperienceOrb. The map counts how many orbs of each XP value
 * this single entity represents: value -> number of orbs.
 */
public interface MergedOrb {

    Map<Integer, Integer> orbmerge$values();

    void orbmerge$replaceValues(Map<Integer, Integer> values);

    /** Recomputes the orb's total value from the map; true when positive. */
    default boolean orbmerge$refreshTotal() {
        return false;
    }
}
