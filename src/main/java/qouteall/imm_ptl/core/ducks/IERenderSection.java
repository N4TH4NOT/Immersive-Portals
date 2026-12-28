package qouteall.imm_ptl.core.ducks;

import net.minecraft.client.SectionUpdateTracker;

public interface IERenderSection {
    void portal_fullyReset();
    
    long portal_getMark();
    
    void portal_setMark(long arg);
    
    SectionUpdateTracker.SectionDirtyState ip_getDirtyState();
}
