package com.arzh.vexor.client.render.screen;

/**
 * Binding contract between the settings screen and wherever settings live.
 *
 * <p>The screen only ever talks to this interface. The platform layer adapts
 * {@code core.VexorSettings} (owned by the core part) to it, so the screen
 * has no dependency on config files or persistence format. Option ids come
 * from {@link OptionCatalog}.
 */
public interface SettingsAccess {

    boolean getToggle(String optionId);

    void setToggle(String optionId, boolean value);

    /** Stepped numeric value; range/step are defined by the catalog. */
    int getStepped(String optionId);

    void setStepped(String optionId, int value);

    /** Index into the catalog choice list for this option. */
    int getChoice(String optionId);

    void setChoice(String optionId, int choiceIndex);
}
