package com.arzh.vexor.lightforge.common.chunk;

import com.arzh.vexor.lightforge.common.light.SectionLightData;

public interface ExtendedChunk {

    SectionLightData[] getBlockNibbles();

    void setBlockNibbles(SectionLightData[] nibbles);

    SectionLightData[] getSkyNibbles();

    void setSkyNibbles(SectionLightData[] nibbles);

    boolean[] getSkyEmptinessMap();

    void setSkyEmptinessMap(boolean[] emptinessMap);

    boolean[] getBlockEmptinessMap();

    void setBlockEmptinessMap(boolean[] emptinessMap);
}
