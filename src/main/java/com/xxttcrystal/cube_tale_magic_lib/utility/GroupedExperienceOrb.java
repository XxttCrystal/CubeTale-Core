package com.xxttcrystal.cube_tale_magic_lib.utility;

/** Uses vanilla's saved Count field so large drops need at most eleven physical orbs. */
public interface GroupedExperienceOrb {
    void cubeMagic$setExperienceCount(int count);
    int cubeMagic$getExperienceCount();
}
