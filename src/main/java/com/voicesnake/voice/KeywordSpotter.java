package com.voicesnake.voice;

import java.util.Optional;

/**
 * Decides which recogniser hypotheses are allowed to move the snake.
 *
 * <p>Filters run in order:
 *
 * <ol>
 *   <li>the phrase must contain a word from {@link CommandGrammar};
 *   <li>a partial hypothesis must satisfy the configured {@link PartialPolicy};
 *   <li>final hypotheses must clear a confidence threshold, so a mumbled or half-heard word is
 *       dropped instead of sending the snake into itself;
 *   <li>a repeat of the same command within the debounce window is ignored, which is what stops a
 *       partial hypothesis and the matching final hypothesis from counting twice.
 * </ol>
 */
public final class KeywordSpotter {

    private final CommandGrammar grammar;
    private final double minConfidence;
    private final long debounceMillis;
    private final PartialPolicy partialPolicy;

    private GameCommand lastCommand;
    private long lastAcceptedAtMillis = Long.MIN_VALUE;
    private GameCommand pendingPartial;

    private int rejectedUnknown;
    private int rejectedLowConfidence;
    private int rejectedDuplicate;
    private int rejectedUnconfirmed;

    public KeywordSpotter(CommandGrammar grammar) {
        this(grammar, 0.65, 900, PartialPolicy.CONFIRMED);
    }

    public KeywordSpotter(
            CommandGrammar grammar,
            double minConfidence,
            long debounceMillis,
            PartialPolicy partialPolicy) {
        this.grammar = grammar;
        this.minConfidence = minConfidence;
        this.debounceMillis = debounceMillis;
        this.partialPolicy = partialPolicy;
    }

    /**
     * @param result the latest hypothesis
     * @param nowMillis current time, injected so the debounce logic stays testable
     */
    public Optional<SpottedCommand> accept(RecognitionResult result, long nowMillis) {
        if (result.isEmpty()) {
            return Optional.empty();
        }

        Optional<GameCommand> match = grammar.lastCommandIn(result.text());
        if (match.isEmpty()) {
            rejectedUnknown++;
            return Optional.empty();
        }
        GameCommand command = match.get();

        if (result.partial() && !passesPartialPolicy(command)) {
            return Optional.empty();
        }
        if (!result.partial()) {
            pendingPartial = null;
        }

        if (result.hasConfidence() && result.confidence() < minConfidence) {
            rejectedLowConfidence++;
            return Optional.empty();
        }

        if (command == lastCommand && nowMillis - lastAcceptedAtMillis < debounceMillis) {
            rejectedDuplicate++;
            return Optional.empty();
        }

        lastCommand = command;
        lastAcceptedAtMillis = nowMillis;
        return Optional.of(
                new SpottedCommand(command, result.text(), result.confidence(), result.partial()));
    }

    private boolean passesPartialPolicy(GameCommand command) {
        return switch (partialPolicy) {
            case IGNORE -> false;
            case IMMEDIATE -> true;
            case CONFIRMED -> confirmPartial(command);
        };
    }

    private boolean confirmPartial(GameCommand command) {
        boolean confirmed = command == pendingPartial;
        pendingPartial = command;
        if (!confirmed) {
            rejectedUnconfirmed++;
        }
        return confirmed;
    }

    public int rejectedUnknown() {
        return rejectedUnknown;
    }

    public int rejectedLowConfidence() {
        return rejectedLowConfidence;
    }

    public int rejectedDuplicate() {
        return rejectedDuplicate;
    }

    public int rejectedUnconfirmed() {
        return rejectedUnconfirmed;
    }

    public int totalRejected() {
        return rejectedUnknown + rejectedLowConfidence + rejectedDuplicate + rejectedUnconfirmed;
    }
}
