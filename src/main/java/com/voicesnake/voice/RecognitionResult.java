package com.voicesnake.voice;

/**
 * One hypothesis from the recogniser.
 *
 * @param text words recognised so far, lower case and space separated
 * @param confidence acoustic confidence in {@code [0,1]}, or {@link Double#NaN} for partial
 *     hypotheses which Vosk emits without a score
 * @param partial true while the utterance is still in progress
 */
public record RecognitionResult(String text, double confidence, boolean partial) {

    public static RecognitionResult partial(String text) {
        return new RecognitionResult(text, Double.NaN, true);
    }

    public static RecognitionResult finalResult(String text, double confidence) {
        return new RecognitionResult(text, confidence, false);
    }

    public boolean hasConfidence() {
        return !Double.isNaN(confidence);
    }

    public boolean isEmpty() {
        return text == null || text.isBlank();
    }
}
