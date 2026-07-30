package com.voicesnake.voice;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The closed vocabulary the game listens for.
 *
 * <p>A general purpose recogniser will happily transcribe anything it hears, which is useless for a
 * game: background conversation turns into random movement. Restricting the recogniser to this word
 * list (and rejecting everything else) is the first half of keyword spotting.
 */
public final class CommandGrammar {

    private final Map<String, GameCommand> vocabulary;

    private CommandGrammar(Map<String, GameCommand> vocabulary) {
        this.vocabulary = vocabulary;
    }

    public static CommandGrammar defaultGrammar() {
        Map<String, GameCommand> words = new LinkedHashMap<>();
        put(words, GameCommand.UP, "up", "north", "climb");
        put(words, GameCommand.DOWN, "down", "south", "drop");
        put(words, GameCommand.LEFT, "left", "west");
        put(words, GameCommand.RIGHT, "right", "east");
        put(words, GameCommand.FASTER, "faster", "speed");
        put(words, GameCommand.SLOWER, "slower", "slow");
        put(words, GameCommand.PAUSE, "pause", "stop", "freeze");
        put(words, GameCommand.RESUME, "resume", "go", "continue");
        put(words, GameCommand.RESTART, "restart", "again", "reset");
        put(words, GameCommand.QUIT, "quit", "exit");
        return new CommandGrammar(words);
    }

    private static void put(Map<String, GameCommand> target, GameCommand command, String... words) {
        for (String word : words) {
            target.put(word, command);
        }
    }

    /** Every word the recogniser is allowed to output, alphabetically ordered. */
    public Set<String> words() {
        return new TreeSet<>(vocabulary.keySet());
    }

    public Optional<GameCommand> lookup(String word) {
        if (word == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(vocabulary.get(word.trim().toLowerCase(Locale.ROOT)));
    }

    /**
     * Returns the last command mentioned in a phrase.
     *
     * <p>Recognisers emit a growing hypothesis such as {@code "left left up"} while the player keeps
     * talking. The most recent word is the one the player means right now, so matching from the end
     * keeps the game responsive instead of replaying stale words.
     */
    public Optional<GameCommand> lastCommandIn(String phrase) {
        if (phrase == null || phrase.isBlank()) {
            return Optional.empty();
        }
        String[] tokens = phrase.trim().toLowerCase(Locale.ROOT).split("\\s+");
        for (int i = tokens.length - 1; i >= 0; i--) {
            Optional<GameCommand> match = lookup(tokens[i]);
            if (match.isPresent()) {
                return match;
            }
        }
        return Optional.empty();
    }

    /**
     * Builds the JSON grammar Vosk expects: a list of allowed phrases plus {@code [unk]} so that
     * anything outside the vocabulary is reported as unknown rather than force-fitted to a command.
     */
    public String toVoskGrammarJson() {
        List<String> entries = new ArrayList<>();
        for (String word : words()) {
            entries.add('"' + word + '"');
        }
        entries.add("\"[unk]\"");
        return "[" + String.join(", ", entries) + "]";
    }
}
