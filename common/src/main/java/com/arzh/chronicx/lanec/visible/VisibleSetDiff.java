package com.arzh.chronicx.lanec.visible;

import java.util.*;

/** Frame-to-frame change of a VisibleSet: what to upload, free, or re-sort. */
public record VisibleSetDiff(List<SectionKey> entered, List<SectionKey> exited,
                             List<SectionKey> retained, List<SectionKey> layerChanged) {
    public VisibleSetDiff {
        entered = List.copyOf(entered); exited = List.copyOf(exited);
        retained = List.copyOf(retained); layerChanged = List.copyOf(layerChanged);
    }

    public static VisibleSetDiff between(VisibleSet before, VisibleSet after) {
        List<SectionKey> entered = new ArrayList<>(), exited = new ArrayList<>(),
                retained = new ArrayList<>(), layerChanged = new ArrayList<>();
        for (VisibleSet.Entry e : after.entries()) {
            var old = before.get(e.key());
            if (old.isEmpty()) entered.add(e.key());
            else {
                retained.add(e.key());
                if (old.get().layerMask() != e.layerMask()) layerChanged.add(e.key());
            }
        }
        for (VisibleSet.Entry e : before.entries())
            if (!after.contains(e.key())) exited.add(e.key());
        return new VisibleSetDiff(entered, exited, retained, layerChanged);
    }

    public int unionSize() { return entered.size() + exited.size() + retained.size(); }
    /** 0 = identical frame, 1 = complete turnover. */
    public double churn() {
        int u = unionSize();
        return u == 0 ? 0.0 : (double) (entered.size() + exited.size()) / u;
    }
    /** Retained share of the union (Jaccard similarity); 1 when both empty. */
    public double stability() {
        int u = unionSize();
        return u == 0 ? 1.0 : (double) retained.size() / u;
    }
    public boolean isEmpty() { return entered.isEmpty() && exited.isEmpty() && layerChanged.isEmpty(); }
}
