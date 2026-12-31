// Adapted from MiToverG422/ONextBox (ee2d691), ui/layout/BottomBarAutoCollapse.kt
package com.mi.couiopen17

enum class CouiOpen17BottomBarAutoCollapse(internal val preferenceValue: String) {
    Left("left"),
    Right("right"),
    Bottom("bottom"),
    Off("off");

    internal val isSide: Boolean get() = this == Left || this == Right
}
