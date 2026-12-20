// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

/**
 * Which of the motor's composition primitives plays an iOS tap, and how strongly.
 *
 * iOS gives each tap an intensity and a sharpness (0..1), and its synthesizer turns them into a
 * waveform: the sharpness into the pitch, the intensity into the height, which it makes much
 * lower for a sharp tap than for a dull one. The detector reads back a strength and a pitch;
 * this reads iOS's two values back out of them. Fitted to taps whose values iOS's own patterns
 * give (Library/Audio/Tunings/Generic/Haptics/Patterns), as the detector read them on iOS 27.2:
 *
 *   tap                       intensity  sharpness   strength  pitch
 *   UIImpact light (switch)   0.70       0.146       0.65       78 Hz
 *   keyboard input            0.51       0.31        0.23      148 Hz
 *   keyboard deletion         0.45       0.313       0.17      150 Hz
 *   keyboard separator        0.43       0.64        0.07      261 Hz
 *
 * A strong dull tap (Haptic Touch's) is a thud, a faint dull one a low tick, a light sharp one a
 * tick, and the rest clicks. A shape the motor lacks falls back to the click or tick it has.
 * The shapes are VibrationEffect.Composition's PRIMITIVE_* values.
 */
final class TapShape {
    static final int CLICK = 1, THUD = 2, TICK = 7, LOW_TICK = 8;

    private TapShape() {}

    /** iOS's sharpness of a tap the detector heard at `hz`. */
    static float sharpness(float hz) {
        return clamp(0.146f + 0.0027f * (hz - 78));
    }

    /** iOS's intensity of a tap the detector heard at `strength` and `hz`. */
    static float intensity(float strength, float hz) {
        // The synthesizer's height for an intensity of 1 at this pitch; intensity goes as its square.
        double full = 1.33 * Math.exp(-0.00686 * (hz - 78));
        return clamp((float) Math.sqrt(Math.max(0, strength) / full));
    }

    static int of(float intensity, float sharpness, boolean thud, boolean lowTick) {
        if (sharpness < 0.25f) {
            if (thud && intensity >= 0.85f) return THUD;       // Haptic Touch: 0.925 at 0.188
            if (lowTick && intensity < 0.5f) return LOW_TICK;  // a slider's min edge: 0.3 at 0.146
        }
        // The space bar (0.43 at 0.64), a button's release (0.26 at 0.65).
        return sharpness >= 0.55f && intensity < 0.6f ? TICK : CLICK;
    }

    /** The primitive's scale: iOS's intensity, with a floor so that the faintest is felt. */
    static float scale(float intensity) {
        return 0.3f + 0.7f * clamp(intensity);
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
