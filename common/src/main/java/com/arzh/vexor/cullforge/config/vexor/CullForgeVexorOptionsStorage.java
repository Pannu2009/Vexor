package com.arzh.vexor.cullforge.config.vexor;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.config.CullForgeConfig;
import com.arzh.vexor.cullforge.config.option.LeavesCullingMode;

public class CullForgeVexorOptionsStorage {

    public CullForgeConfig getData() {
        return CullForge.CONFIG;
    }

    public void save() {
        CullForge.saveConfig();
    }

    public boolean getCloudCulling() {
        return getData().cloudCulling;
    }

    public void setCloudCulling(boolean value) {
        getData().cloudCulling = value;
    }

    public boolean getSignTextCulling() {
        return getData().signTextCulling;
    }

    public void setSignTextCulling(boolean value) {
        getData().signTextCulling = value;
    }

    public boolean getRainCulling() {
        return getData().rainCulling;
    }

    public void setRainCulling(boolean value) {
        getData().rainCulling = value;
    }

    public boolean getBeaconBeamCulling() {
        return getData().beaconBeamCulling;
    }

    public void setBeaconBeamCulling(boolean value) {
        getData().beaconBeamCulling = value;
    }

    public boolean getUseBlockStateCulling() {
        return getData().useBlockStateCulling;
    }

    public void setUseBlockStateCulling(boolean value) {
        getData().useBlockStateCulling = value;
    }

    public boolean getEndGatewayCulling() {
        return getData().endGatewayCulling;
    }

    public void setEndGatewayCulling(boolean value) {
        getData().endGatewayCulling = value;
    }

    public boolean getIncludeMangroveRoots() {
        return getData().includeMangroveRoots;
    }

    public void setIncludeMangroveRoots(boolean value) {
        getData().includeMangroveRoots = value;
    }

    public int getLeavesCullingAmount() {
        return getData().leavesCullingAmount;
    }

    public void setLeavesCullingAmount(int value) {
        getData().leavesCullingAmount = value;
    }

    public LeavesCullingMode getLeavesCullingMode() {
        return getData().leavesCullingMode;
    }

    public void setLeavesCullingMode(LeavesCullingMode value) {
        getData().leavesCullingMode = value;
    }
}
