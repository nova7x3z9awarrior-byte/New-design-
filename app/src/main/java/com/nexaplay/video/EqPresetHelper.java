package com.nexaplay.video;

import androidx.annotation.NonNull;

/**
 * Pure-Java 10-band Equalizer preset table matching standard 60Hz..16kHz bands.
 * Preserves existing PrefsManager preset indices (0=Flat, 1..18=presets, -1=custom).
 */
final class EqPresetHelper {
    private EqPresetHelper() {}

    static final float[] BAND_FREQUENCIES_HZ = {
            60f, 170f, 310f, 600f, 1000f, 3000f, 6000f, 12000f, 14000f, 16000f
    };

    static final class Preset {
        final String name;
        final float preAmpDb;
        final float[] bands;

        Preset(String name, float preAmpDb, float[] bands) {
            this.name = name;
            this.preAmpDb = preAmpDb;
            this.bands = bands;
        }
    }

    private static final Preset[] PRESETS = {
            new Preset("Classical", 12f, new float[]{0f, 0f, 0f, 0f, 0f, 0f, -7.2f, -7.2f, -7.2f, -9.6f}),
            new Preset("Club", 6f, new float[]{0f, 0f, 8f, 5.6f, 5.6f, 5.6f, 3.2f, 0f, 0f, 0f}),
            new Preset("Dance", 5f, new float[]{9.6f, 7.2f, 2.4f, 0f, 0f, -5.6f, -7.2f, -7.2f, 0f, 0f}),
            new Preset("Full Bass", 5f, new float[]{-8f, 9.6f, 9.6f, 5.6f, 1.6f, -4f, -8f, -10.4f, -11.2f, -11.2f}),
            new Preset("Full Bass & Treble", 4f, new float[]{7.2f, 5.6f, 0f, -7.2f, -4.8f, 1.6f, 8f, 11.2f, 12f, 12f}),
            new Preset("Full Treble", 3f, new float[]{-9.6f, -9.6f, -9.6f, -4f, 2.4f, 11.2f, 16f, 16f, 16f, 16.8f}),
            new Preset("Headphones", 4f, new float[]{4.8f, 11.2f, 5.6f, -3.2f, -2.4f, 1.6f, 4.8f, 9.6f, 12.8f, 14.4f}),
            new Preset("Large Hall", 5f, new float[]{10.4f, 10.4f, 5.6f, 5.6f, 0f, -4.8f, -4.8f, -4.8f, 0f, 0f}),
            new Preset("Live", 7f, new float[]{-4.8f, 0f, 4f, 5.6f, 5.6f, 5.6f, 4f, 2.4f, 2.4f, 2.4f}),
            new Preset("Party", 6f, new float[]{7.2f, 7.2f, 0f, 0f, 0f, 0f, 0f, 0f, 7.2f, 7.2f}),
            new Preset("Pop", 6f, new float[]{-1.6f, 4.8f, 7.2f, 8f, 5.6f, 0f, -2.4f, -2.4f, -1.6f, -1.6f}),
            new Preset("Reggae", 8f, new float[]{0f, 0f, 0f, -5.6f, 0f, 6.4f, 6.4f, 0f, 0f, 0f}),
            new Preset("Rock", 5f, new float[]{8f, 4.8f, -5.6f, -8f, -3.2f, 4f, 8.8f, 11.2f, 11.2f, 11.2f}),
            new Preset("Ska", 6f, new float[]{-2.4f, -4.8f, -4f, 0f, 4f, 5.6f, 8.8f, 9.6f, 11.2f, 9.6f}),
            new Preset("Soft", 5f, new float[]{4.8f, 1.6f, 0f, -2.4f, 0f, 4f, 8f, 9.6f, 11.2f, 12f}),
            new Preset("Soft Rock", 7f, new float[]{4f, 4f, 2.4f, 0f, -4f, -5.6f, -3.2f, 0f, 2.4f, 8.8f}),
            new Preset("Techno", 5f, new float[]{8f, 5.6f, 0f, -5.6f, -4.8f, 0f, 8f, 9.6f, 9.6f, 8.8f}),
            new Preset("Vocal Clarity", 6f, new float[]{-3f, -2f, 0f, 2.5f, 5.5f, 7f, 6.5f, 4.5f, 3f, 2f})
    };

    static int getBandCount() {
        return BAND_FREQUENCIES_HZ.length;
    }

    static float getBandFrequency(int index) {
        if (index < 0 || index >= BAND_FREQUENCIES_HZ.length) return 1000f;
        return BAND_FREQUENCIES_HZ[index];
    }

    static int getPresetCount() {
        return PRESETS.length;
    }

    @NonNull
    static String getPresetName(int zeroBasedIndex) {
        if (zeroBasedIndex < 0 || zeroBasedIndex >= PRESETS.length) return "Flat";
        return PRESETS[zeroBasedIndex].name;
    }

    @NonNull
    static Preset getPreset(int zeroBasedIndex) {
        if (zeroBasedIndex < 0 || zeroBasedIndex >= PRESETS.length) {
            return new Preset("Flat", 12f, new float[BAND_FREQUENCIES_HZ.length]);
        }
        return PRESETS[zeroBasedIndex];
    }
}
