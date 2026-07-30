package com.voicesnake;

import com.voicesnake.bench.LatencyBenchmark;
import com.voicesnake.game.SnakeGame;
import com.voicesnake.ui.GameWindow;
import com.voicesnake.voice.CommandGrammar;
import com.voicesnake.voice.KeywordSpotter;
import com.voicesnake.voice.MicrophoneVoiceInput;
import com.voicesnake.voice.PartialPolicy;
import com.voicesnake.voice.VoiceActivityDetector;
import com.voicesnake.voice.VoicePipeline;
import com.voicesnake.voice.VoskSpeechEngine;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Entry point for both the game and the offline benchmark. */
public final class Main {

    private static final int DEFAULT_BUFFER_BYTES = 3200; // 100 ms at 16 kHz mono 16-bit

    public static void main(String[] args) throws Exception {
        Map<String, String> options = parseArgs(args);
        if (options.containsKey("help")) {
            printUsage();
            return;
        }

        Path model = Path.of(options.getOrDefault("model", defaultModelPath()));
        int bufferBytes = Integer.parseInt(options.getOrDefault("buffer", String.valueOf(DEFAULT_BUFFER_BYTES)));
        double minConfidence = Double.parseDouble(options.getOrDefault("confidence", "0.65"));
        PartialPolicy partials =
                PartialPolicy.valueOf(
                        options.getOrDefault("partials", "confirmed").toUpperCase(Locale.ROOT));

        if (options.containsKey("benchmark")) {
            new LatencyBenchmark(model, Path.of(options.get("benchmark")), minConfidence).run();
            return;
        }

        String[] grid = options.getOrDefault("grid", "20x18").split("x");
        SnakeGame game = new SnakeGame(Integer.parseInt(grid[0]), Integer.parseInt(grid[1]));

        CommandGrammar grammar = CommandGrammar.defaultGrammar();
        VoskSpeechEngine engine =
                new VoskSpeechEngine(model, grammar, MicrophoneVoiceInput.SAMPLE_RATE);
        double chunkMillis = MicrophoneVoiceInput.chunkMillis(bufferBytes);
        VoicePipeline pipeline =
                new VoicePipeline(
                        engine,
                        VoiceActivityDetector.forChunkMillis(chunkMillis),
                        new KeywordSpotter(grammar, minConfidence, 900, partials),
                        chunkMillis);

        MicrophoneVoiceInput voiceInput = new MicrophoneVoiceInput(pipeline, bufferBytes);
        voiceInput.start();
        Runtime.getRuntime().addShutdownHook(new Thread(voiceInput::close));

        System.out.printf(
                "Listening at %d byte buffer (%.0f ms chunks), confidence >= %.2f, partials %s%n",
                bufferBytes,
                chunkMillis,
                minConfidence,
                partials.name().toLowerCase(Locale.ROOT));
        System.out.println("Commands: " + String.join(" ", grammar.words()));

        SwingUtilities.invokeLater(
                () -> {
                    try {
                        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                    } catch (Exception ignored) {
                        // The cross-platform look and feel is a perfectly good fallback.
                    }
                    new GameWindow(game, voiceInput, grammar).show();
                });
    }

    private static String defaultModelPath() {
        String fromEnv = System.getenv("VOSK_MODEL");
        return fromEnv != null ? fromEnv : "model";
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (!args[i].startsWith("--")) {
                continue;
            }
            String key = args[i].substring(2);
            if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                options.put(key, args[++i]);
            } else {
                options.put(key, "true");
            }
        }
        return options;
    }

    private static void printUsage() {
        System.out.println(
                """
                Voice Snake

                  --model <dir>          Vosk model directory (default: $VOSK_MODEL or ./model)
                  --buffer <bytes>       microphone read size, 3200 = 100 ms (default: 3200)
                  --confidence <0..1>    minimum acoustic confidence to accept (default: 0.65)
                  --partials <mode>      ignore | immediate | confirmed (default: confirmed)
                  --grid <WxH>           board size (default: 20x18)
                  --benchmark <dir>      measure accuracy and latency over labelled .wav clips
                  --help                 show this message
                """);
    }
}
