package com.voicesnake.voice;

/**
 * Energy based voice activity detection over 16-bit mono PCM.
 *
 * <p>Feeding every microphone chunk to the recogniser wastes CPU and lets room noise produce
 * spurious words. This gate tracks the ambient noise floor and only reports speech while the frame
 * energy rises clearly above it, with a hangover so that the short pauses inside a word do not cut
 * the utterance in half.
 */
public final class VoiceActivityDetector {

    private static final double SILENT_FRAME_DB = -100.0;

    /** Silence tolerated inside one utterance, roughly the length of a stop consonant. */
    public static final double DEFAULT_HANGOVER_MILLIS = 250;

    private final double marginDb;
    private final double absoluteFloorDb;
    private final int hangoverFrames;
    private final double noiseAdaptation;

    private double noiseFloorDb = -60.0;
    private int hangoverRemaining;
    private boolean speaking;
    private double lastLevelDb = SILENT_FRAME_DB;

    public VoiceActivityDetector() {
        this(12.0, -55.0, 5, 0.02);
    }

    /**
     * Builds a detector whose hangover lasts a fixed wall-clock time.
     *
     * <p>Expressing the hangover in frames alone makes it depend on the buffer size, so a large
     * buffer would hold an utterance open for seconds and destroy the latency measurement.
     */
    public static VoiceActivityDetector forChunkMillis(double chunkMillis) {
        int frames = (int) Math.max(1, Math.ceil(DEFAULT_HANGOVER_MILLIS / chunkMillis));
        return new VoiceActivityDetector(12.0, -55.0, frames, 0.02);
    }

    /**
     * @param marginDb how far above the noise floor a frame must sit to count as speech
     * @param absoluteFloorDb hard lower bound, stops a silent room adapting down to nothing
     * @param hangoverFrames frames of silence tolerated before an utterance is considered finished
     * @param noiseAdaptation smoothing factor for the noise floor estimate, between 0 and 1
     */
    public VoiceActivityDetector(
            double marginDb, double absoluteFloorDb, int hangoverFrames, double noiseAdaptation) {
        this.marginDb = marginDb;
        this.absoluteFloorDb = absoluteFloorDb;
        this.hangoverFrames = hangoverFrames;
        this.noiseAdaptation = noiseAdaptation;
    }

    /** Root mean square level of a little-endian 16-bit mono frame, in dBFS. */
    public static double levelDb(byte[] pcm, int length) {
        if (length < 2) {
            return SILENT_FRAME_DB;
        }
        long sumSquares = 0;
        int samples = length / 2;
        for (int i = 0; i + 1 < length; i += 2) {
            int sample = (short) ((pcm[i + 1] << 8) | (pcm[i] & 0xFF));
            sumSquares += (long) sample * sample;
        }
        double rms = Math.sqrt((double) sumSquares / samples);
        if (rms <= 0) {
            return SILENT_FRAME_DB;
        }
        return 20.0 * Math.log10(rms / 32768.0);
    }

    /** Feeds one frame and returns true while the detector considers the player to be speaking. */
    public boolean accept(byte[] pcm, int length) {
        lastLevelDb = levelDb(pcm, length);
        boolean loudEnough = lastLevelDb > Math.max(noiseFloorDb + marginDb, absoluteFloorDb);

        if (loudEnough) {
            hangoverRemaining = hangoverFrames;
            speaking = true;
        } else {
            noiseFloorDb = (1 - noiseAdaptation) * noiseFloorDb + noiseAdaptation * lastLevelDb;
            speaking = hangoverRemaining > 0;
            if (hangoverRemaining > 0) {
                hangoverRemaining--;
            }
        }
        return speaking;
    }

    /** True on the frame where an utterance begins, used to timestamp the start of speech. */
    public boolean isSpeaking() {
        return speaking;
    }

    public double lastLevelDb() {
        return lastLevelDb;
    }

    public double noiseFloorDb() {
        return noiseFloorDb;
    }

    public double thresholdDb() {
        return Math.max(noiseFloorDb + marginDb, absoluteFloorDb);
    }

    public void reset() {
        speaking = false;
        hangoverRemaining = 0;
        lastLevelDb = SILENT_FRAME_DB;
    }
}
