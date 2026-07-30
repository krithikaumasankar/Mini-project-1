package com.voicesnake.voice;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

/**
 * {@link SpeechEngine} backed by Vosk, running fully offline against a local acoustic model.
 *
 * <p>The recogniser is constructed with the command grammar rather than the model's full
 * dictionary. That both raises accuracy on the handful of words the game cares about and lets Vosk
 * label anything else as {@code [unk]}.
 */
public final class VoskSpeechEngine implements SpeechEngine {

    private final Model model;
    private final Recognizer recognizer;

    public VoskSpeechEngine(Path modelDirectory, CommandGrammar grammar, float sampleRate)
            throws IOException {
        if (!Files.isDirectory(modelDirectory)) {
            throw new IOException(
                    "Vosk model directory not found: "
                            + modelDirectory.toAbsolutePath()
                            + "\nDownload vosk-model-small-en-us-0.15 and unzip it there.");
        }
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        this.model = new Model(modelDirectory.toString());
        this.recognizer = new Recognizer(model, sampleRate, grammar.toVoskGrammarJson());
        this.recognizer.setWords(true);
    }

    @Override
    public boolean accept(byte[] pcm, int length) {
        return recognizer.acceptWaveForm(pcm, length);
    }

    @Override
    public RecognitionResult result() {
        return parseFinal(recognizer.getResult());
    }

    @Override
    public RecognitionResult partialResult() {
        return parsePartial(recognizer.getPartialResult());
    }

    @Override
    public RecognitionResult finalResult() {
        return parseFinal(recognizer.getFinalResult());
    }

    @Override
    public void close() {
        recognizer.close();
        model.close();
    }

    /** Extracts {@code partial} from a Vosk partial hypothesis. */
    static RecognitionResult parsePartial(String json) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        JsonElement partial = object.get("partial");
        return RecognitionResult.partial(partial == null ? "" : partial.getAsString());
    }

    /**
     * Extracts {@code text} plus a per-utterance confidence.
     *
     * <p>Vosk scores each word separately; the weakest word is what decides whether the utterance is
     * trustworthy, so the minimum is used rather than an average that a run of filler words could
     * inflate.
     */
    static RecognitionResult parseFinal(String json) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        JsonElement text = object.get("text");
        String phrase = text == null ? "" : text.getAsString();

        double confidence = Double.NaN;
        JsonElement words = object.get("result");
        if (words != null && words.isJsonArray()) {
            JsonArray array = words.getAsJsonArray();
            for (JsonElement element : array) {
                JsonElement conf = element.getAsJsonObject().get("conf");
                if (conf == null) {
                    continue;
                }
                double value = conf.getAsDouble();
                confidence = Double.isNaN(confidence) ? value : Math.min(confidence, value);
            }
        }
        return RecognitionResult.finalResult(phrase, confidence);
    }
}
