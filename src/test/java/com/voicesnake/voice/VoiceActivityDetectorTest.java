package com.voicesnake.voice;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VoiceActivityDetectorTest {

    private static final int FRAME_SAMPLES = 800; // 50 ms at 16 kHz

    private static byte[] tone(double amplitude) {
        byte[] frame = new byte[FRAME_SAMPLES * 2];
        for (int i = 0; i < FRAME_SAMPLES; i++) {
            short sample = (short) (Math.sin(2 * Math.PI * 220 * i / 16_000.0) * amplitude * 32_767);
            frame[i * 2] = (byte) (sample & 0xFF);
            frame[i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
        }
        return frame;
    }

    private static byte[] silence() {
        return new byte[FRAME_SAMPLES * 2];
    }

    @Test
    void reportsSilenceForAnEmptyRoom() {
        VoiceActivityDetector vad = new VoiceActivityDetector();
        for (int i = 0; i < 20; i++) {
            assertFalse(vad.accept(silence(), silence().length));
        }
    }

    @Test
    void detectsALoudFrameAsSpeech() {
        VoiceActivityDetector vad = new VoiceActivityDetector();
        byte[] loud = tone(0.4);
        assertTrue(vad.accept(loud, loud.length));
        assertTrue(vad.isSpeaking());
    }

    @Test
    void hangoverKeepsTheUtteranceOpenAcrossAShortGap() {
        VoiceActivityDetector vad = new VoiceActivityDetector(12.0, -55.0, 3, 0.02);
        byte[] loud = tone(0.4);
        vad.accept(loud, loud.length);

        assertTrue(vad.accept(silence(), FRAME_SAMPLES * 2), "gap frame 1 still counts as speech");
        assertTrue(vad.accept(silence(), FRAME_SAMPLES * 2), "gap frame 2 still counts as speech");
        assertTrue(vad.accept(silence(), FRAME_SAMPLES * 2), "gap frame 3 still counts as speech");
        assertFalse(vad.accept(silence(), FRAME_SAMPLES * 2), "hangover exhausted");
    }

    @Test
    void hangoverLastsTheSameWallClockTimeAtAnyBufferSize() {
        for (double chunkMillis : new double[] {25, 50, 100, 400}) {
            VoiceActivityDetector vad = VoiceActivityDetector.forChunkMillis(chunkMillis);
            byte[] loud = tone(0.4);
            vad.accept(loud, loud.length);

            int silentFrames = 0;
            while (vad.accept(silence(), FRAME_SAMPLES * 2)) {
                silentFrames++;
                if (silentFrames > 100) {
                    break;
                }
            }

            double heldMillis = silentFrames * chunkMillis;
            assertTrue(
                    heldMillis >= VoiceActivityDetector.DEFAULT_HANGOVER_MILLIS
                            && heldMillis < VoiceActivityDetector.DEFAULT_HANGOVER_MILLIS + chunkMillis,
                    "chunk " + chunkMillis + " ms held the utterance open for " + heldMillis + " ms");
        }
    }

    @Test
    void quietRoomToneStaysBelowTheAbsoluteFloor() {
        VoiceActivityDetector vad = new VoiceActivityDetector();
        byte[] hum = tone(0.0005);
        assertFalse(vad.accept(hum, hum.length));
    }

    @Test
    void levelIsHigherForLouderAudio() {
        double quiet = VoiceActivityDetector.levelDb(tone(0.01), FRAME_SAMPLES * 2);
        double loud = VoiceActivityDetector.levelDb(tone(0.5), FRAME_SAMPLES * 2);
        assertTrue(loud > quiet + 20, "expected a clear level difference, got " + quiet + " vs " + loud);
    }
}
