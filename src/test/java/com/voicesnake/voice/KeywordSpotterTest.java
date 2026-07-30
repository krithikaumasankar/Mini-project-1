package com.voicesnake.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class KeywordSpotterTest {

    private final CommandGrammar grammar = CommandGrammar.defaultGrammar();

    @Test
    void acceptsAConfidentInVocabularyWord() {
        KeywordSpotter spotter = new KeywordSpotter(grammar);
        Optional<SpottedCommand> spotted =
                spotter.accept(RecognitionResult.finalResult("left", 0.92), 1_000);

        assertTrue(spotted.isPresent());
        assertEquals(GameCommand.LEFT, spotted.get().command());
        assertFalse(spotted.get().fromPartial());
    }

    @Test
    void dropsBackgroundSpeechThatContainsNoCommand() {
        KeywordSpotter spotter = new KeywordSpotter(grammar);
        assertTrue(spotter.accept(RecognitionResult.finalResult("the kettle boiled", 0.99), 1_000).isEmpty());
        assertEquals(1, spotter.rejectedUnknown());
    }

    @Test
    void dropsAMumbledCommandBelowTheConfidenceThreshold() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.IMMEDIATE);
        assertTrue(spotter.accept(RecognitionResult.finalResult("right", 0.31), 1_000).isEmpty());
        assertEquals(1, spotter.rejectedLowConfidence());
    }

    @Test
    void debounceStopsThePartialAndFinalOfOneWordFiringTwice() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.IMMEDIATE);

        assertTrue(spotter.accept(RecognitionResult.partial("up"), 1_000).isPresent());
        assertTrue(spotter.accept(RecognitionResult.finalResult("up", 0.95), 1_150).isEmpty());
        assertEquals(1, spotter.rejectedDuplicate());
    }

    @Test
    void theSameCommandIsAcceptedAgainOnceTheWindowExpires() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.IMMEDIATE);

        assertTrue(spotter.accept(RecognitionResult.finalResult("down", 0.9), 1_000).isPresent());
        assertTrue(spotter.accept(RecognitionResult.finalResult("down", 0.9), 2_000).isPresent());
    }

    @Test
    void aDifferentCommandIsNeverDebounced() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.IMMEDIATE);

        assertTrue(spotter.accept(RecognitionResult.finalResult("left", 0.9), 1_000).isPresent());
        assertTrue(spotter.accept(RecognitionResult.finalResult("up", 0.9), 1_050).isPresent());
    }

    @Test
    void immediatePolicyFiresOnTheFirstPartialAndMarksItAsEarly() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.IMMEDIATE);
        SpottedCommand spotted = spotter.accept(RecognitionResult.partial("faster"), 500).orElseThrow();

        assertEquals(GameCommand.FASTER, spotted.command());
        assertTrue(spotted.fromPartial());
    }

    @Test
    void ignorePolicyWaitsForTheFinalHypothesis() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.IGNORE);
        assertTrue(spotter.accept(RecognitionResult.partial("left"), 500).isEmpty());
        assertTrue(spotter.accept(RecognitionResult.finalResult("left", 0.9), 700).isPresent());
    }

    @Test
    void confirmedPolicyNeedsTheSameCommandTwiceInARow() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.CONFIRMED);

        assertTrue(spotter.accept(RecognitionResult.partial("down"), 500).isEmpty());
        assertTrue(spotter.accept(RecognitionResult.partial("down"), 550).isPresent());
        assertEquals(1, spotter.rejectedUnconfirmed());
    }

    @Test
    void confirmedPolicyDiscardsAHypothesisTheRecogniserRevises() {
        KeywordSpotter spotter = new KeywordSpotter(grammar, 0.65, 900, PartialPolicy.CONFIRMED);

        // Mid-word, "down" is briefly decoded as "up"; the revision arrives before it is confirmed.
        assertTrue(spotter.accept(RecognitionResult.partial("up"), 500).isEmpty());
        assertTrue(spotter.accept(RecognitionResult.partial("down"), 550).isEmpty());
        SpottedCommand spotted = spotter.accept(RecognitionResult.partial("down"), 600).orElseThrow();

        assertEquals(GameCommand.DOWN, spotted.command());
    }

    @Test
    void ignoresEmptyHypotheses() {
        KeywordSpotter spotter = new KeywordSpotter(grammar);
        assertTrue(spotter.accept(RecognitionResult.partial(""), 100).isEmpty());
        assertEquals(0, spotter.totalRejected());
    }
}
