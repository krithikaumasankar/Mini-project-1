package com.voicesnake.bench;

import com.voicesnake.audio.PcmAudioFile;
import com.voicesnake.voice.CommandGrammar;
import com.voicesnake.voice.GameCommand;
import com.voicesnake.voice.KeywordSpotter;
import com.voicesnake.voice.LatencyTracker;
import com.voicesnake.voice.MicrophoneVoiceInput;
import com.voicesnake.voice.PartialPolicy;
import com.voicesnake.voice.SpottedCommand;
import com.voicesnake.voice.VoiceActivityDetector;
import com.voicesnake.voice.VoicePipeline;
import com.voicesnake.voice.VoskSpeechEngine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Measures recognition accuracy and latency for every combination of audio buffer size and {@link
 * PartialPolicy}.
 *
 * <p>Those are the two knobs that decide how the game feels. A large buffer decodes efficiently but
 * forces the player to wait for it to fill; acting on partial hypotheses removes the wait for
 * end-of-speech but risks committing to a word the recogniser is about to revise. Running the real
 * pipeline over labelled clips turns both trade-offs into numbers instead of a guess.
 *
 * <p>Clips are replayed in real time so the reported figures match what a player experiences.
 * Expected commands come from the file name, e.g. {@code left_01.wav}.
 */
public final class LatencyBenchmark {

    private static final int[] BUFFER_SIZES = {1600, 3200, 6400, 12800};

    private final Path modelDirectory;
    private final Path clipDirectory;
    private final double minConfidence;

    public LatencyBenchmark(Path modelDirectory, Path clipDirectory, double minConfidence) {
        this.modelDirectory = modelDirectory;
        this.clipDirectory = clipDirectory;
        this.minConfidence = minConfidence;
    }

    public void run() throws Exception {
        List<Path> clips;
        try (var stream = Files.list(clipDirectory)) {
            clips = stream.filter(p -> p.toString().endsWith(".wav")).sorted().toList();
        }
        if (clips.isEmpty()) {
            throw new IOException("No .wav clips in " + clipDirectory.toAbsolutePath());
        }

        System.out.println();
        System.out.println("Voice Snake — recognition benchmark");
        System.out.printf(
                Locale.ROOT,
                "clips: %d   model: %s   confidence >= %.2f%n",
                clips.size(),
                modelDirectory.getFileName(),
                minConfidence);
        System.out.println();
        System.out.println(
                "| buffer | chunk | partials | accuracy | response mean | p95 | onset mean | rejected |");
        System.out.println(
                "|-------:|------:|:---------|---------:|--------------:|----:|-----------:|---------:|");

        List<Result> results = new ArrayList<>();
        List<String> misses = new ArrayList<>();
        for (int bufferBytes : BUFFER_SIZES) {
            for (PartialPolicy policy : PartialPolicy.values()) {
                Result result = measure(bufferBytes, policy, clips, misses);
                results.add(result);
                System.out.printf(
                        Locale.ROOT,
                        "| %d B | %.0f ms | %s | %d/%d | %.0f ms | %d ms | %.0f ms | %d |%n",
                        bufferBytes,
                        MicrophoneVoiceInput.chunkMillis(bufferBytes),
                        policy.name().toLowerCase(Locale.ROOT),
                        result.correct,
                        result.total,
                        result.response.mean(),
                        result.response.percentile(95),
                        result.onset.mean(),
                        result.rejected);
            }
        }

        Optional<Result> best =
                results.stream()
                        .filter(r -> r.correct == r.total)
                        .min(Comparator.comparingDouble(r -> r.onset.mean()));
        System.out.println();
        best.ifPresentOrElse(
                r ->
                        System.out.printf(
                                Locale.ROOT,
                                "Fastest setting that recognised every clip: %d B buffer, %s partials,"
                                        + " %.0f ms mean onset-to-action.%n",
                                r.bufferBytes,
                                r.policy.name().toLowerCase(Locale.ROOT),
                                r.onset.mean()),
                () -> System.out.println("No configuration recognised every clip."));

        if (!misses.isEmpty()) {
            System.out.println();
            System.out.println("Misrecognised:");
            misses.forEach(miss -> System.out.println("  " + miss));
        }
    }

    private Result measure(
            int bufferBytes, PartialPolicy policy, List<Path> clips, List<String> misses)
            throws Exception {
        CommandGrammar grammar = CommandGrammar.defaultGrammar();
        double chunkMillis = MicrophoneVoiceInput.chunkMillis(bufferBytes);

        try (VoskSpeechEngine engine =
                new VoskSpeechEngine(modelDirectory, grammar, MicrophoneVoiceInput.SAMPLE_RATE)) {
            KeywordSpotter spotter = new KeywordSpotter(grammar, minConfidence, 900, policy);
            VoicePipeline pipeline =
                    new VoicePipeline(
                            engine,
                            VoiceActivityDetector.forChunkMillis(chunkMillis),
                            spotter,
                            chunkMillis);

            int correct = 0;
            for (Path clip : clips) {
                GameCommand expected = expectedCommand(clip);
                AtomicReference<GameCommand> heard = new AtomicReference<>();

                byte[] pcm = PcmAudioFile.read(clip);
                byte[] buffer = new byte[bufferBytes];
                for (int offset = 0; offset < pcm.length; offset += bufferBytes) {
                    int length = Math.min(bufferBytes, pcm.length - offset);
                    System.arraycopy(pcm, offset, buffer, 0, length);
                    long chunkStart = System.currentTimeMillis();
                    pipeline.process(
                            buffer,
                            length,
                            chunkStart,
                            (SpottedCommand command) -> heard.compareAndSet(null, command.command()));
                    sleepRemainder(chunkStart, chunkMillis);
                }
                // Trailing silence lets the detector close the utterance the way it would live.
                byte[] silence = new byte[bufferBytes];
                for (int i = 0; i < (int) Math.ceil(800 / chunkMillis); i++) {
                    long chunkStart = System.currentTimeMillis();
                    pipeline.process(
                            silence,
                            silence.length,
                            chunkStart,
                            (SpottedCommand command) -> heard.compareAndSet(null, command.command()));
                    sleepRemainder(chunkStart, chunkMillis);
                }

                pipeline.flush(System.currentTimeMillis(), command -> heard.compareAndSet(null, command.command()));

                if (expected != null && expected == heard.get()) {
                    correct++;
                } else {
                    misses.add(
                            String.format(
                                    "%5d B  %-9s  %-14s expected %-7s got %-7s (heard \"%s\")",
                                    bufferBytes,
                                    policy.name().toLowerCase(Locale.ROOT),
                                    clip.getFileName(),
                                    expected,
                                    heard.get(),
                                    pipeline.lastHeard()));
                }
            }

            return new Result(
                    bufferBytes,
                    policy,
                    correct,
                    clips.size(),
                    pipeline.responseLatency(),
                    pipeline.onsetLatency(),
                    spotter.totalRejected());
        }
    }

    private static void sleepRemainder(long chunkStart, double chunkMillis) throws InterruptedException {
        long elapsed = System.currentTimeMillis() - chunkStart;
        long remaining = (long) chunkMillis - elapsed;
        if (remaining > 0) {
            Thread.sleep(remaining);
        }
    }

    private static GameCommand expectedCommand(Path clip) {
        String name = clip.getFileName().toString();
        String label = name.split("[_.]")[0];
        return CommandGrammar.defaultGrammar().lookup(label).orElse(null);
    }

    private record Result(
            int bufferBytes,
            PartialPolicy policy,
            int correct,
            int total,
            LatencyTracker response,
            LatencyTracker onset,
            int rejected) {}
}
