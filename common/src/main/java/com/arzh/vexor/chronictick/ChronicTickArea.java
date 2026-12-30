package com.arzh.vexor.chronictick;

/**
 * The optimisation areas named by the ChronicTick behaviour spec (section 10).
 *
 * <p>Each area has a config key segment and one or more package segments used
 * to recognise which area a mixin class belongs to. Package segments are
 * matched as whole dot-separated parts of a fully qualified class name, so
 * {@code com.arzh.vexor.chronictick.mixin.world.FooMixin} and
 * {@code com.arzh.vexor.chronictick.world.mixin.FooMixin} both belong to
 * {@link #WORLD}.
 */
public enum ChronicTickArea {
    WORLD("world", "world"),
    CHUNK("chunk", "chunk"),
    AI("ai", "ai"),
    ENTITY("entity", "entity"),
    BLOCK("block", "block"),
    HOPPER("block.hopper", "hopper"),
    SHAPES("shapes", "shapes", "shape"),
    COLLECTIONS("collections", "collections", "collection"),
    ALLOC("alloc", "alloc", "allocation");

    private final String configKey;
    private final String[] packageSegments;

    ChronicTickArea(String configKey, String... packageSegments) {
        this.configKey = configKey;
        this.packageSegments = packageSegments.clone();
    }

    /** Config key under the {@code chronictick} root, e.g. {@code block.hopper}. */
    public String configKey() {
        return configKey;
    }

    /**
     * Finds the area a mixin class belongs to from its package segments.
     * {@link #HOPPER} is checked before {@link #BLOCK} so a class under both
     * {@code block} and {@code hopper} segments is treated as hopper code,
     * which can be disabled independently (spec section 6.1).
     *
     * @return the matching area, or {@code null} if no segment matches
     */
    public static ChronicTickArea fromMixinClassName(String mixinClassName) {
        if (mixinClassName == null || mixinClassName.isBlank()) {
            return null;
        }
        String padded = "." + mixinClassName + ".";
        // Hopper first: it is the more specific area nested under block.
        if (HOPPER.matches(padded)) {
            return HOPPER;
        }
        for (ChronicTickArea area : values()) {
            if (area != HOPPER && area.matches(padded)) {
                return area;
            }
        }
        return null;
    }

    private boolean matches(String paddedClassName) {
        for (String segment : packageSegments) {
            if (paddedClassName.contains("." + segment + ".")) {
                return true;
            }
        }
        return false;
    }
}
