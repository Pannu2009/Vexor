package com.arzh.vexor.client.render.screen;

/** The three one-click quality bundles offered above the option list. */
public enum QualityPreset {
    FASTEST("vexor.screen.preset.fastest"),
    BALANCED("vexor.screen.preset.balanced"),
    BEST_VIDEO("vexor.screen.preset.best_video");

    private final String labelKey;

    QualityPreset(String labelKey) {
        this.labelKey = labelKey;
    }

    public String labelKey() {
        return labelKey;
    }
}
