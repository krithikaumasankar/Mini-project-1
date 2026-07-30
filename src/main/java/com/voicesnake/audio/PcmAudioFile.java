package com.voicesnake.audio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

/** Loads a WAV file as the 16 kHz mono 16-bit PCM the recogniser expects. */
public final class PcmAudioFile {

    public static final AudioFormat TARGET =
            new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, 16_000f, 16, 1, 2, 16_000f, false);

    private PcmAudioFile() {}

    public static byte[] read(Path file) throws IOException, UnsupportedAudioFileException {
        try (InputStream in = Files.newInputStream(file);
                AudioInputStream raw = AudioSystem.getAudioInputStream(new java.io.BufferedInputStream(in))) {
            AudioInputStream converted =
                    raw.getFormat().matches(TARGET) ? raw : AudioSystem.getAudioInputStream(TARGET, raw);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = converted.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }
}
