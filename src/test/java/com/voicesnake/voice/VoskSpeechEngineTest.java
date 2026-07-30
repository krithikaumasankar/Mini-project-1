package com.voicesnake.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Covers the JSON shapes Vosk emits; no model or native library is loaded. */
class VoskSpeechEngineTest {

    @Test
    void readsAPartialHypothesis() {
        RecognitionResult result = VoskSpeechEngine.parsePartial("{\"partial\" : \"left\"}");
        assertEquals("left", result.text());
        assertTrue(result.partial());
        assertFalse(result.hasConfidence());
    }

    @Test
    void anEmptyPartialIsNotAHypothesis() {
        assertTrue(VoskSpeechEngine.parsePartial("{\"partial\" : \"\"}").isEmpty());
    }

    @Test
    void confidenceIsTheWeakestWordInTheUtterance() {
        String json =
                """
                {"result" : [
                   {"conf" : 0.94, "end" : 0.75, "start" : 0.45, "word" : "go"},
                   {"conf" : 0.42, "end" : 1.20, "start" : 0.75, "word" : "left"}
                 ], "text" : "go left"}
                """;

        RecognitionResult result = VoskSpeechEngine.parseFinal(json);
        assertEquals("go left", result.text());
        assertFalse(result.partial());
        assertEquals(0.42, result.confidence(), 1e-9);
    }

    @Test
    void handlesAFinalResultWithoutWordScores() {
        RecognitionResult result = VoskSpeechEngine.parseFinal("{\"text\" : \"up\"}");
        assertEquals("up", result.text());
        assertFalse(result.hasConfidence());
    }

    @Test
    void handlesTheEmptyFinalResultVoskEmitsForSilence() {
        assertTrue(VoskSpeechEngine.parseFinal("{\"text\" : \"\"}").isEmpty());
    }
}
