package com.voicesnake.voice;

/**
 * How much of an unfinished utterance the game is willing to act on.
 *
 * <p>Vosk only finalises an utterance after it detects the trailing silence, so waiting for a final
 * hypothesis costs hundreds of milliseconds. Acting on partial hypotheses removes that wait but
 * risks committing to a word the recogniser is about to revise: mid-word, "down" briefly looks like
 * "up".
 */
public enum PartialPolicy {

    /** Most accurate, slowest. Only finalised utterances move the snake. */
    IGNORE,

    /** Fastest, least accurate. The first partial containing a command wins. */
    IMMEDIATE,

    /** Fires once the same command survives two consecutive partials, costing one extra chunk. */
    CONFIRMED
}
