package com.voicesnake.voice;

/**
 * Minimal streaming speech recogniser contract.
 *
 * <p>Keeping the game behind this interface means the whole command pipeline can be exercised in
 * tests without loading a 40 MB acoustic model or opening a microphone.
 */
public interface SpeechEngine extends AutoCloseable {

    /**
     * Feeds one chunk of 16 kHz little-endian 16-bit mono PCM.
     *
     * @return true when the chunk completed an utterance and {@link #result()} is available
     */
    boolean accept(byte[] pcm, int length);

    /** Hypothesis for the utterance that just finished. */
    RecognitionResult result();

    /** Best guess so far for the utterance still in progress. */
    RecognitionResult partialResult();

    /** Flushes whatever audio is buffered and ends the current utterance. */
    RecognitionResult finalResult();

    @Override
    void close();
}
