package com.voicesnake.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;

class VoicePipelineTest {

    private static final int FRAME_BYTES = 1600; // 50 ms at 16 kHz

    /** Replays a scripted sequence of hypotheses so the pipeline can be tested without an acoustic model. */
    private static final class ScriptedEngine implements SpeechEngine {
        private final Deque<RecognitionResult> script = new ArrayDeque<>();
        private RecognitionResult pending = RecognitionResult.partial("");
        private int chunksAccepted;

        void queue(RecognitionResult... results) {
            script.addAll(List.of(results));
        }

        @Override
        public boolean accept(byte[] pcm, int length) {
            chunksAccepted++;
            pending = script.isEmpty() ? RecognitionResult.partial("") : script.poll();
            return !pending.partial();
        }

        @Override
        public RecognitionResult result() {
            return pending;
        }

        @Override
        public RecognitionResult partialResult() {
            return pending;
        }

        @Override
        public RecognitionResult finalResult() {
            return script.isEmpty() ? RecognitionResult.finalResult("", 1.0) : script.poll();
        }

        @Override
        public void close() {}
    }

    private static byte[] loud() {
        byte[] frame = new byte[FRAME_BYTES];
        for (int i = 0; i < FRAME_BYTES / 2; i++) {
            short sample = (short) (Math.sin(2 * Math.PI * 200 * i / 16_000.0) * 0.4 * 32_767);
            frame[i * 2] = (byte) (sample & 0xFF);
            frame[i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
        }
        return frame;
    }

    private static byte[] quiet() {
        return new byte[FRAME_BYTES];
    }

    @Test
    void silenceNeverReachesTheRecogniser() {
        ScriptedEngine engine = new ScriptedEngine();
        VoicePipeline pipeline = newPipeline(engine);

        List<SpottedCommand> commands = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            pipeline.process(quiet(), FRAME_BYTES, 1_000 + i * 50L, commands::add);
        }

        assertEquals(0, engine.chunksAccepted, "VAD should have gated every silent frame");
        assertTrue(commands.isEmpty());
    }

    @Test
    void speechIsDecodedAndTheCommandIsEmitted() {
        ScriptedEngine engine = new ScriptedEngine();
        engine.queue(RecognitionResult.partial("le"), RecognitionResult.partial("left"));
        VoicePipeline pipeline = newPipeline(engine);

        List<SpottedCommand> commands = new ArrayList<>();
        pipeline.process(loud(), FRAME_BYTES, 1_000, commands::add);
        pipeline.process(loud(), FRAME_BYTES, 1_050, commands::add);

        assertEquals(1, commands.size());
        assertEquals(GameCommand.LEFT, commands.get(0).command());
        assertTrue(commands.get(0).fromPartial());
    }

    @Test
    void theChunkBeforeSpeechIsReplayedAsPreRoll() {
        ScriptedEngine engine = new ScriptedEngine();
        VoicePipeline pipeline = newPipeline(engine);

        pipeline.process(quiet(), FRAME_BYTES, 1_000, command -> {});
        pipeline.process(loud(), FRAME_BYTES, 1_050, command -> {});

        assertEquals(2, engine.chunksAccepted, "pre-roll chunk plus the triggering chunk");
    }

    @Test
    void latencyIsRecordedForEveryAcceptedCommand() {
        ScriptedEngine engine = new ScriptedEngine();
        engine.queue(RecognitionResult.partial("up"));
        VoicePipeline pipeline = newPipeline(engine);

        pipeline.process(loud(), FRAME_BYTES, System.currentTimeMillis(), command -> {});

        assertEquals(1, pipeline.responseLatency().count());
        assertEquals(1, pipeline.onsetLatency().count());
        assertTrue(pipeline.responseLatency().last() >= 50, "response includes the 50 ms chunk wait");
    }

    @Test
    void confirmedPartialsDelayTheCommandByOneChunk() {
        ScriptedEngine engine = new ScriptedEngine();
        engine.queue(RecognitionResult.partial("left"), RecognitionResult.partial("left"));
        VoicePipeline pipeline = newPipeline(engine, PartialPolicy.CONFIRMED);

        List<SpottedCommand> commands = new ArrayList<>();
        pipeline.process(loud(), FRAME_BYTES, 1_000, commands::add);
        assertTrue(commands.isEmpty(), "first partial only arms the command");

        pipeline.process(loud(), FRAME_BYTES, 1_050, commands::add);
        assertEquals(1, commands.size());
    }

    @Test
    void endOfSpeechFlushesTheRecogniser() {
        ScriptedEngine engine = new ScriptedEngine();
        engine.queue(RecognitionResult.partial(""), RecognitionResult.finalResult("pause", 0.9));
        VoicePipeline pipeline = newPipeline(engine);

        List<SpottedCommand> commands = new ArrayList<>();
        pipeline.process(loud(), FRAME_BYTES, 1_000, commands::add);
        pipeline.process(quiet(), FRAME_BYTES, 1_050, commands::add);
        for (int i = 0; i < 20 && commands.isEmpty(); i++) {
            pipeline.process(quiet(), FRAME_BYTES, 1_100 + i * 50L, commands::add);
        }

        assertEquals(1, commands.size());
        assertEquals(GameCommand.PAUSE, commands.get(0).command());
    }

    private static VoicePipeline newPipeline(SpeechEngine engine) {
        return newPipeline(engine, PartialPolicy.IMMEDIATE);
    }

    private static VoicePipeline newPipeline(SpeechEngine engine, PartialPolicy policy) {
        CommandGrammar grammar = CommandGrammar.defaultGrammar();
        return new VoicePipeline(
                engine,
                VoiceActivityDetector.forChunkMillis(50),
                new KeywordSpotter(grammar, 0.65, 900, policy),
                50.0);
    }
}
