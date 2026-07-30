package com.voicesnake.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CommandGrammarTest {

    private final CommandGrammar grammar = CommandGrammar.defaultGrammar();

    @Test
    void mapsSynonymsToTheSameCommand() {
        assertEquals(GameCommand.LEFT, grammar.lookup("left").orElseThrow());
        assertEquals(GameCommand.LEFT, grammar.lookup("west").orElseThrow());
        assertEquals(GameCommand.PAUSE, grammar.lookup("freeze").orElseThrow());
    }

    @Test
    void lookupIsCaseAndWhitespaceInsensitive() {
        assertEquals(GameCommand.UP, grammar.lookup("  UP ").orElseThrow());
    }

    @Test
    void rejectsWordsOutsideTheVocabulary() {
        assertTrue(grammar.lookup("banana").isEmpty());
        assertTrue(grammar.lookup("[unk]").isEmpty());
        assertTrue(grammar.lookup(null).isEmpty());
    }

    @Test
    void takesTheMostRecentCommandInAGrowingHypothesis() {
        assertEquals(GameCommand.UP, grammar.lastCommandIn("left left up").orElseThrow());
    }

    @Test
    void ignoresFillerAroundACommand() {
        assertEquals(GameCommand.RIGHT, grammar.lastCommandIn("[unk] right [unk]").orElseThrow());
    }

    @Test
    void returnsEmptyForPhrasesWithNoCommand() {
        assertTrue(grammar.lastCommandIn("the weather is nice").isEmpty());
        assertTrue(grammar.lastCommandIn("   ").isEmpty());
    }

    @Test
    void voskGrammarListsEveryWordPlusUnknown() {
        String json = grammar.toVoskGrammarJson();
        assertTrue(json.startsWith("["));
        assertTrue(json.endsWith("]"));
        assertTrue(json.contains("\"[unk]\""));
        for (String word : grammar.words()) {
            assertTrue(json.contains('"' + word + '"'), "missing " + word);
        }
    }
}
