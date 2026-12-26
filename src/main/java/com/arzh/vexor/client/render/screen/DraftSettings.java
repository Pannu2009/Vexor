package com.arzh.vexor.client.render.screen;

import java.util.HashMap;
import java.util.Map;

/**
 * In-memory {@link SettingsAccess} used as the screen's editing draft.
 *
 * <p>Seeded from a live settings object; edits land here first. Apply copies
 * the draft back into the live object, Esc simply throws the draft away.
 * Unknown ids fall back to catalog defaults so a fresh install (empty live
 * settings) still shows sane values.
 */
public final class DraftSettings implements SettingsAccess {

    private final Map<String, Boolean> toggles = new HashMap<>();
    private final Map<String, Integer> stepped = new HashMap<>();
    private final Map<String, Integer> choices = new HashMap<>();

    /** Draft seeded with catalog defaults only. */
    public DraftSettings() {
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            switch (option.kind()) {
                case TOGGLE -> toggles.put(option.id(), option.defaultToggle());
                case STEPPED -> stepped.put(option.id(), option.defaultStepped());
                case CHOICE -> choices.put(option.id(), option.defaultChoice());
            }
        }
    }

    /** Draft seeded from live settings, falling back to defaults per option. */
    public DraftSettings(SettingsAccess live) {
        this();
        if (live != null) {
            adoptValuesFrom(live);
        }
    }

    public void adoptValuesFrom(SettingsAccess source) {
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            switch (option.kind()) {
                case TOGGLE -> toggles.put(option.id(), source.getToggle(option.id()));
                case STEPPED -> stepped.put(option.id(), clampStepped(option, source.getStepped(option.id())));
                case CHOICE -> choices.put(option.id(), clampChoice(option, source.getChoice(option.id())));
            }
        }
    }

    /** Writes every draft value into the target (the Apply action). */
    public void commitTo(SettingsAccess target) {
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            switch (option.kind()) {
                case TOGGLE -> target.setToggle(option.id(), getToggle(option.id()));
                case STEPPED -> target.setStepped(option.id(), getStepped(option.id()));
                case CHOICE -> target.setChoice(option.id(), getChoice(option.id()));
            }
        }
    }

    @Override
    public boolean getToggle(String optionId) {
        Boolean value = toggles.get(optionId);
        if (value != null) {
            return value;
        }
        OptionCatalog.Option option = OptionCatalog.byId(optionId);
        return option != null && option.defaultToggle();
    }

    @Override
    public void setToggle(String optionId, boolean value) {
        toggles.put(optionId, value);
    }

    @Override
    public int getStepped(String optionId) {
        Integer value = stepped.get(optionId);
        if (value != null) {
            return value;
        }
        OptionCatalog.Option option = OptionCatalog.byId(optionId);
        return option != null ? option.defaultStepped() : 0;
    }

    @Override
    public void setStepped(String optionId, int value) {
        OptionCatalog.Option option = OptionCatalog.byId(optionId);
        stepped.put(optionId, option != null ? clampStepped(option, value) : value);
    }

    @Override
    public int getChoice(String optionId) {
        Integer value = choices.get(optionId);
        if (value != null) {
            return value;
        }
        OptionCatalog.Option option = OptionCatalog.byId(optionId);
        return option != null ? option.defaultChoice() : 0;
    }

    @Override
    public void setChoice(String optionId, int choiceIndex) {
        OptionCatalog.Option option = OptionCatalog.byId(optionId);
        choices.put(optionId, option != null ? clampChoice(option, choiceIndex) : choiceIndex);
    }

    private static int clampStepped(OptionCatalog.Option option, int value) {
        int clamped = Math.max(option.min(), Math.min(option.max(), value));
        // Snap to the step grid anchored at min, so slider positions are exact.
        int steps = Math.round((clamped - option.min()) / (float) option.step());
        return option.min() + steps * option.step();
    }

    private static int clampChoice(OptionCatalog.Option option, int index) {
        return Math.max(0, Math.min(option.choices().size() - 1, index));
    }
}
