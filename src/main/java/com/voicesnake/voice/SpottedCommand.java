package com.voicesnake.voice;

/**
 * A command the spotter accepted, along with the evidence behind it.
 *
 * @param command the action to apply
 * @param heard the raw phrase the recogniser produced
 * @param confidence acoustic confidence, {@link Double#NaN} when the command came from a partial
 *     hypothesis
 * @param fromPartial true when the command fired early, before the utterance finished
 */
public record SpottedCommand(
        GameCommand command, String heard, double confidence, boolean fromPartial) {}
