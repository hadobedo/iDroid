// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

/** iOS taps, as the detector reads them, to iOS's values and the motor's primitives (TapShape). */
public final class TapShapeTest {
    private static void near(String what, float want, float got) {
        if (Math.abs(want - got) > 0.05f) throw new AssertionError(what + ": " + got + ", not " + want);
    }

    private static void shape(int want, float strength, float hz, boolean thud, boolean lowTick) {
        int got = TapShape.of(TapShape.intensity(strength, hz), TapShape.sharpness(hz), thud, lowTick);
        if (got != want) throw new AssertionError(strength + " at " + hz + " Hz: " + got + ", not " + want);
    }

    public static void main(String[] args) {
        // Detector readings of taps whose values iOS's patterns give.
        float[][] taps = {  // strength, Hz, iOS's intensity, sharpness
            {0.65f, 78, 0.70f, 0.146f},   // UIImpact light (a switch)
            {0.23f, 148, 0.51f, 0.31f},   // keyboard input
            {0.17f, 150, 0.45f, 0.313f},  // keyboard deletion
            {0.07f, 261, 0.43f, 0.64f},   // keyboard separator
        };
        for (float[] t : taps) {
            near("intensity at " + t[1] + " Hz", t[2], TapShape.intensity(t[0], t[1]));
            near("sharpness at " + t[1] + " Hz", t[3], TapShape.sharpness(t[1]));
        }
        shape(TapShape.CLICK, 0.65f, 78, true, true);   // a switch
        shape(TapShape.CLICK, 0.23f, 148, true, true);  // a key
        shape(TapShape.TICK, 0.07f, 261, true, true);   // the space bar
        shape(TapShape.THUD, 1f, 95, true, true);       // Haptic Touch (the detector tops out at 1), 0.925 at 0.188
        shape(TapShape.LOW_TICK, 0.12f, 78, true, true);  // a slider's min edge, 0.3 at 0.146
        shape(TapShape.CLICK, 1f, 95, false, false);
        shape(TapShape.CLICK, 0.12f, 78, false, false);
        near("scale of 0", 0.3f, TapShape.scale(0));
        near("scale of 1", 1f, TapShape.scale(1.4f));
        System.out.println("TapShapeTest: ok");
    }
}
