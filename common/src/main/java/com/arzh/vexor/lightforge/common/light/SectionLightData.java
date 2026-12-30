package com.arzh.vexor.lightforge.common.light;

import net.minecraft.world.level.chunk.DataLayer;

import java.util.Arrays;

/**
 * Light values for one 16x16x16 chunk section, packed two values per byte in
 * the same layout vanilla uses, with a private working copy that the lighting
 * thread mutates and a published copy that readers use.
 */
public final class SectionLightData {

    public static final int ARRAY_SIZE = 16 * 16 * 16 / 2;

    public static final int STATE_UNINITIALISED = 0;
    public static final int STATE_NULL = 1;
    public static final int STATE_HIDDEN = 2;
    public static final int STATE_INITIALISED = 3;

    private byte[] working;
    private int workingState;
    private volatile byte[] published;
    private volatile int publishedState;
    private boolean dirty;

    public SectionLightData() {
        this(null, STATE_UNINITIALISED);
    }

    public SectionLightData(byte[] bytes) {
        this(bytes, false);
    }

    public SectionLightData(byte[] bytes, boolean isNullNibble) {
        this(bytes, isNullNibble ? STATE_NULL
                : bytes == null ? STATE_UNINITIALISED : STATE_INITIALISED);
    }

    public SectionLightData(byte[] bytes, int state) {
        if (bytes != null && bytes.length != ARRAY_SIZE) {
            throw new IllegalArgumentException("Data of wrong length: " + bytes.length);
        }
        this.working = bytes;
        this.workingState = state;
        this.published = bytes == null ? null : bytes.clone();
        this.publishedState = state;
        this.dirty = false;
    }

    public static SectionLightData fromVanilla(DataLayer nibble) {
        if (nibble == null) {
            SectionLightData data = new SectionLightData();
            data.setNull();
            data.updateVisible();
            return data;
        }
        return new SectionLightData(nibble.getData().clone(), STATE_INITIALISED);
    }

    public DataLayer toVanillaNibble() {
        byte[] data = this.published;
        if (data == null || this.publishedState == STATE_NULL
                || this.publishedState == STATE_UNINITIALISED) {
            return new DataLayer();
        }
        return new DataLayer(data.clone());
    }

    public SaveState getSaveState() {
        if ((this.workingState == STATE_INITIALISED || this.workingState == STATE_HIDDEN)
                && this.working != null) {
            return new SaveState(this.working.clone(), this.workingState);
        }
        return new SaveState(null, this.workingState);
    }

    private static int index(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    private static int read(byte[] data, int index) {
        if (data == null) {
            return 0;
        }
        int packed = data[index >> 1] & 0xFF;
        return (index & 1) == 0 ? packed & 0xF : packed >>> 4;
    }

    public int getUpdating(int x, int y, int z) {
        return getUpdating(index(x, y, z));
    }

    public int getUpdating(int index) {
        if (this.workingState == STATE_NULL || this.workingState == STATE_UNINITIALISED) {
            return 0;
        }
        return read(this.working, index);
    }

    public int getVisible(int x, int y, int z) {
        return getVisible(index(x, y, z));
    }

    public int getVisible(int index) {
        if (this.publishedState == STATE_NULL || this.publishedState == STATE_UNINITIALISED) {
            return 0;
        }
        return read(this.published, index);
    }

    public void set(int x, int y, int z, int value) {
        set(index(x, y, z), value);
    }

    public void set(int index, int value) {
        ensureWorking();
        int slot = index >> 1;
        int packed = this.working[slot] & 0xFF;
        if ((index & 1) == 0) {
            packed = (packed & 0xF0) | (value & 0xF);
        } else {
            packed = (packed & 0x0F) | ((value & 0xF) << 4);
        }
        this.working[slot] = (byte) packed;
        this.dirty = true;
    }

    private void ensureWorking() {
        if (this.working == null) {
            this.working = new byte[ARRAY_SIZE];
        }
        if (this.workingState != STATE_INITIALISED && this.workingState != STATE_HIDDEN) {
            this.workingState = STATE_INITIALISED;
        }
    }

    /** Fill every cell with the top layer of {@code other} (the section above). */
    public void extrudeLower(SectionLightData other) {
        ensureWorking();
        for (int z = 0; z < 16; ++z) {
            for (int x = 0; x < 16; ++x) {
                int value = other == null ? 0 : other.getUpdating(x, 15, z);
                for (int y = 0; y < 16; ++y) {
                    set(x, y, z, value);
                }
            }
        }
        this.dirty = true;
    }

    public void setFull() {
        ensureWorking();
        Arrays.fill(this.working, (byte) 0xFF);
        this.workingState = STATE_INITIALISED;
        this.dirty = true;
    }

    public void setZero() {
        ensureWorking();
        Arrays.fill(this.working, (byte) 0);
        this.workingState = STATE_INITIALISED;
        this.dirty = true;
    }

    public void setNonNull() {
        ensureWorking();
        this.dirty = true;
    }

    public void setNull() {
        this.working = null;
        this.workingState = STATE_NULL;
        this.dirty = true;
    }

    public void setUninitialised() {
        this.working = null;
        this.workingState = STATE_UNINITIALISED;
        this.dirty = true;
    }

    public void setHidden() {
        if (this.workingState == STATE_INITIALISED) {
            this.workingState = STATE_HIDDEN;
            this.dirty = true;
        }
    }

    public boolean isDirty() {
        return this.dirty || this.workingState != this.publishedState;
    }

    public boolean isNullNibbleUpdating() {
        return this.workingState == STATE_NULL;
    }

    public boolean isNullNibbleVisible() {
        return this.publishedState == STATE_NULL;
    }

    public boolean isUninitialisedUpdating() {
        return this.workingState == STATE_UNINITIALISED;
    }

    public boolean isUninitialisedVisible() {
        return this.publishedState == STATE_UNINITIALISED;
    }

    public boolean isInitialisedUpdating() {
        return this.workingState == STATE_INITIALISED;
    }

    public boolean isInitialisedVisible() {
        return this.publishedState == STATE_INITIALISED;
    }

    public boolean isHiddenUpdating() {
        return this.workingState == STATE_HIDDEN;
    }

    public boolean isHiddenVisible() {
        return this.publishedState == STATE_HIDDEN;
    }

    public int getStateUpdating() {
        return this.workingState;
    }

    /** Publish the working copy to readers. Returns true if anything changed. */
    public boolean updateVisible() {
        if (!isDirty()) {
            return false;
        }
        this.published = this.working == null ? null : this.working.clone();
        this.publishedState = this.workingState;
        this.dirty = false;
        return true;
    }

    @Override
    public String toString() {
        return "SectionLightData[state=" + this.workingState + ", dirty=" + this.dirty + "]";
    }

    public static final class SaveState {
        public final byte[] data;
        public final int state;

        public SaveState(byte[] data, int state) {
            this.data = data;
            this.state = state;
        }
    }
}
