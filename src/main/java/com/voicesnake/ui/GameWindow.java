package com.voicesnake.ui;

import com.voicesnake.game.SnakeGame;
import com.voicesnake.voice.CommandGrammar;
import com.voicesnake.voice.GameCommand;
import com.voicesnake.voice.MicrophoneVoiceInput;
import com.voicesnake.voice.SpottedCommand;
import java.awt.BorderLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Wires the game loop to the voice queue.
 *
 * <p>Rendering runs at a fixed 60 Hz while the simulation only advances every {@code tickMillis},
 * so changing the speed never changes how smooth the HUD feels. Commands are drained on the Swing
 * thread, which keeps all mutation of the game state single threaded.
 */
public final class GameWindow {

    private static final int FRAME_MILLIS = 16;

    private final SnakeGame game;
    private final MicrophoneVoiceInput voiceInput;
    private final GamePanel panel;
    private final JFrame frame;

    private long lastTick = System.currentTimeMillis();

    public GameWindow(SnakeGame game, MicrophoneVoiceInput voiceInput, CommandGrammar grammar) {
        this.game = game;
        this.voiceInput = voiceInput;
        this.panel = new GamePanel(game, voiceInput.pipeline(), grammar);

        frame = new JFrame("Voice Snake — offline speech control");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setLayout(new BorderLayout());
        frame.add(panel, BorderLayout.CENTER);
        frame.pack();
        frame.setLocationRelativeTo(null);

        panel.setFocusable(true);
        panel.addKeyListener(new KeyboardFallback());
    }

    public void show() {
        frame.setVisible(true);
        panel.requestFocusInWindow();
        new Timer(FRAME_MILLIS, event -> step()).start();
    }

    private void step() {
        SpottedCommand command;
        while ((command = voiceInput.poll()) != null) {
            game.apply(command.command());
            panel.setLastCommand(command);
        }

        long now = System.currentTimeMillis();
        if (now - lastTick >= game.tickMillis()) {
            lastTick = now;
            game.tick();
        }
        panel.repaint();
    }

    /**
     * Keyboard input remains available. Voice is an additional channel rather than a replacement, and
     * a sighted keyboard user still needs a way to recover if the microphone is unavailable.
     */
    private final class KeyboardFallback extends KeyAdapter {
        @Override
        public void keyPressed(KeyEvent event) {
            switch (event.getKeyCode()) {
                case KeyEvent.VK_UP -> game.apply(GameCommand.UP);
                case KeyEvent.VK_DOWN -> game.apply(GameCommand.DOWN);
                case KeyEvent.VK_LEFT -> game.apply(GameCommand.LEFT);
                case KeyEvent.VK_RIGHT -> game.apply(GameCommand.RIGHT);
                case KeyEvent.VK_SPACE -> game.apply(GameCommand.PAUSE);
                case KeyEvent.VK_R -> game.apply(GameCommand.RESTART);
                case KeyEvent.VK_M -> {
                    voiceInput.setMuted(!voiceInput.isMuted());
                    panel.setStatus(voiceInput.isMuted() ? "microphone muted" : "listening");
                }
                case KeyEvent.VK_ESCAPE -> SwingUtilities.getWindowAncestor(panel).dispose();
                default -> {}
            }
        }
    }
}
