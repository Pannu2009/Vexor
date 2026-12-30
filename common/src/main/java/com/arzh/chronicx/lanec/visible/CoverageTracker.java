package com.arzh.chronicx.lanec.visible;

/** Running frame statistics over successive VisibleSets (single render thread). */
public final class CoverageTracker {
    private VisibleSet previous = VisibleSet.empty();
    private long frames, totalEntered, totalExited, totalLayerChanged, sizeSum;
    private int peakSize;
    private VisibleSetDiff lastDiff = VisibleSetDiff.between(previous, previous);

    public VisibleSetDiff update(VisibleSet current) {
        lastDiff = VisibleSetDiff.between(previous, current);
        frames++;
        totalEntered += lastDiff.entered().size();
        totalExited += lastDiff.exited().size();
        totalLayerChanged += lastDiff.layerChanged().size();
        sizeSum += current.size();
        peakSize = Math.max(peakSize, current.size());
        previous = current;
        return lastDiff;
    }

    public void reset() {
        previous = VisibleSet.empty();
        frames = totalEntered = totalExited = totalLayerChanged = sizeSum = 0;
        peakSize = 0;
        lastDiff = VisibleSetDiff.between(previous, previous);
    }

    public long frames() { return frames; }
    public long totalEntered() { return totalEntered; }
    public long totalExited() { return totalExited; }
    public long totalLayerChanged() { return totalLayerChanged; }
    public int peakSize() { return peakSize; }
    public double meanSize() { return frames == 0 ? 0.0 : (double) sizeSum / frames; }
    public VisibleSetDiff lastDiff() { return lastDiff; }
    public VisibleSet current() { return previous; }
}
