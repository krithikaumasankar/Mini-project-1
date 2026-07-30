package com.voicesnake.voice;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * Turns a stream of PCM chunks into game commands.
 *
 * <p>The stage order is deliberate. Voice activity detection runs first so the recogniser only ever
 * sees audio that plausibly contains speech; the chunk immediately before the trigger is replayed as
 * pre-roll because the first consonant of a short word like "up" is usually already half-captured by
 * the time the energy threshold is crossed. Partial hypotheses are consulted on every chunk so a
 * command can fire mid-word, and the utterance is flushed as soon as the detector reports silence
 * instead of waiting for Vosk's own end-pointing.
 *
 * <p>This class holds no microphone or Swing state, which is what makes the same code path usable
 * from the live game, the unit tests and the offline benchmark.
 */
public final class VoicePipeline {

    private final SpeechEngine engine;
    private final VoiceActivityDetector vad;
    private final KeywordSpotter spotter;
    private final LatencyTracker responseLatency = new LatencyTracker();
    private final LatencyTracker onsetLatency = new LatencyTracker();
    private final double chunkMillis;

    private byte[] preRoll;
    private int preRollLength;
    private boolean speaking;
    private long utteranceStartMillis;

    private volatile String lastHeard = "";
    private volatile double lastConfidence = Double.NaN;

    /**
     * @param chunkMillis wall-clock duration of one PCM chunk, added to the measured decode time so
     *     the reported latency includes the time spent waiting for the buffer to fill
     */
    public VoicePipeline(
            SpeechEngine engine,
            VoiceActivityDetector vad,
            KeywordSpotter spotter,
            double chunkMillis) {
        this.engine = engine;
        this.vad = vad;
        this.spotter = spotter;
        this.chunkMillis = chunkMillis;
    }

    /**
     * Processes one chunk of audio.
     *
     * @param nowMillis time the chunk finished being captured
     * @param sink receives every accepted command
     */
    public void process(byte[] pcm, int length, long nowMillis, Consumer<SpottedCommand> sink) {
        boolean speechNow = vad.accept(pcm, length);

        if (speechNow && !speaking) {
            speaking = true;
            utteranceStartMillis = nowMillis - (long) chunkMillis;
            if (preRoll != null) {
                engine.accept(preRoll, preRollLength);
            }
        }

        if (speechNow) {
            boolean utteranceEnded = engine.accept(pcm, length);
            RecognitionResult result =
                    utteranceEnded ? engine.result() : engine.partialResult();
            emit(result, nowMillis, sink);
        } else if (speaking) {
            speaking = false;
            emit(engine.finalResult(), nowMillis, sink);
        }

        rememberPreRoll(pcm, length);
    }

    private void emit(RecognitionResult result, long nowMillis, Consumer<SpottedCommand> sink) {
        if (result.isEmpty()) {
            return;
        }
        lastHeard = result.text();
        if (result.hasConfidence()) {
            lastConfidence = result.confidence();
        }

        Optional<SpottedCommand> command = spotter.accept(result, nowMillis);
        if (command.isEmpty()) {
            return;
        }

        long deliveredAt = System.currentTimeMillis();
        responseLatency.record(Math.max(0, deliveredAt - nowMillis) + (long) chunkMillis);
        onsetLatency.record(Math.max(0, deliveredAt - utteranceStartMillis));
        sink.accept(command.get());
    }

    private void rememberPreRoll(byte[] pcm, int length) {
        if (preRoll == null || preRoll.length < length) {
            preRoll = new byte[length];
        }
        System.arraycopy(pcm, 0, preRoll, 0, length);
        preRollLength = length;
    }

    /** Flushes any audio still buffered, e.g. at the end of a recorded file. */
    public void flush(long nowMillis, Consumer<SpottedCommand> sink) {
        if (speaking) {
            speaking = false;
            emit(engine.finalResult(), nowMillis, sink);
        }
    }

    public LatencyTracker responseLatency() {
        return responseLatency;
    }

    public LatencyTracker onsetLatency() {
        return onsetLatency;
    }

    public KeywordSpotter spotter() {
        return spotter;
    }

    public VoiceActivityDetector detector() {
        return vad;
    }

    public String lastHeard() {
        return lastHeard;
    }

    public double lastConfidence() {
        return lastConfidence;
    }
}
