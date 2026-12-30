package com.arzh.vexor.cullforge.config;

import com.arzh.vexor.cullforge.config.option.LeavesCullingMode;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;

import java.util.ArrayList;
import java.util.List;

public class CullForgeConfig {
    public int version = 0;
    public boolean enableChronicExtraMenu = true;
    public boolean cloudCulling = true;
    public boolean signTextCulling = true;
    public boolean rainCulling = true;
    public List<String> dontCull = new ArrayList<>();
    public boolean useBlockStateCulling = true;
    public boolean useCustomItemFrameRenderer = true;
    public boolean itemFrameMapCulling = true;
    public boolean useItemFrameLOD = true;
    public int itemFrameLODRange = 48;
    public boolean useItemFrame3FaceCulling = true;
    public float itemFrame3FaceCullingRange = 4F;
    public boolean paintingCulling = true;
    public LeavesCullingMode leavesCullingMode = LeavesCullingMode.DEFAULT;
    public int leavesCullingAmount = 2;
    public boolean includeMangroveRoots = false;
    public boolean endGatewayCulling = false;
    public boolean beaconBeamCulling = true;
    public boolean useOnModdedBlocksByDefault = true;
    public Object2BooleanOpenHashMap<String> modCompatibility = new Object2BooleanOpenHashMap<>();

    public CullForgeConfig() {
        modCompatibility.put("minecraft", true);
    }
}
