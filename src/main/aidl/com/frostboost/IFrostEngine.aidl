package com.frostboost;

interface IFrostEngine {

    String readAnimations() = 1;

    String applyAnimations(
        String window,
        String transition,
        String animator
    ) = 2;

    String requestGameMode(
        String packageName,
        int mode
    ) = 3;

    void destroy() = 16777114;
}