package com.voicesnake.voice;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

/**
 * Reads the microphone on its own thread and publishes recognised commands to a queue.
 *
 * <p>Recognition must not share a thread with the game loop: decoding a chunk takes tens of
 * milliseconds and would show up as a visible stutter. The queue is the only thing the two threads
 * share, so the game simply drains it once per frame.
 */
public final class MicrophoneVoiceInput implements Runnable, AutoCloseable {

    public static final float SAMPLE_RATE = 16_000f;

    private final AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
    private final BlockingQueue<SpottedCommand> commands = new LinkedBlockingQueue<>();
    private final VoicePipeline pipeline;
    private final int bufferBytes;

    private volatile boolean running;
    private volatile boolean muted;
    private TargetDataLine line;
    private Thread thread;

    public MicrophoneVoiceInput(VoicePipeline pipeline, int bufferBytes) {
        this.pipeline = pipeline;
        this.bufferBytes = bufferBytes;
    }

    /** Duration of one read, the dominant term in end-to-end latency. */
    public static double chunkMillis(int bufferBytes) {
        return bufferBytes / 2.0 / SAMPLE_RATE * 1000.0;
    }

    public void start() throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("No microphone supporting 16 kHz mono 16-bit PCM");
        }
        line = (TargetDataLine) AudioSystem.getLine(info);
        line.open(format, bufferBytes * 4);
        line.start();
        running = true;
        thread = new Thread(this, "voice-input");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void run() {
        byte[] buffer = new byte[bufferBytes];
        while (running) {
            int read = line.read(buffer, 0, buffer.length);
            if (read <= 0) {
                continue;
            }
            if (muted) {
                continue;
            }
            pipeline.process(buffer, read, System.currentTimeMillis(), commands::add);
        }
    }

    /** Non-blocking; returns null when nothing was said since the last call. */
    public SpottedCommand poll() {
        return commands.poll();
    }

    public boolean isMuted() {
        return muted;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
        if (muted) {
            pipeline.detector().reset();
        }
    }

    public VoicePipeline pipeline() {
        return pipeline;
    }

    @Override
    public void close() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
        if (line != null) {
            line.stop();
            line.close();
        }
    }
}
