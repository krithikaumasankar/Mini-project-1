package com.voicesnake.ui;

import com.voicesnake.game.Cell;
import com.voicesnake.game.GameState;
import com.voicesnake.game.SnakeGame;
import com.voicesnake.voice.CommandGrammar;
import com.voicesnake.voice.LatencyTracker;
import com.voicesnake.voice.SpottedCommand;
import com.voicesnake.voice.VoicePipeline;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JPanel;

/**
 * Draws the board plus a diagnostics panel.
 *
 * <p>The right-hand column is not decoration: the input level, the adaptive threshold and the
 * rejection counters are the only way to see why a command was ignored, and the latency figures are
 * the measurements the project is meant to report.
 */
public final class GamePanel extends JPanel {

    private static final int CELL = 28;
    private static final int SIDEBAR = 320;
    private static final int PADDING = 16;

    private static final Color BACKGROUND = new Color(0x11, 0x14, 0x1A);
    private static final Color GRID = new Color(0x1D, 0x22, 0x2C);
    private static final Color SNAKE_HEAD = new Color(0x6E, 0xE7, 0xB7);
    private static final Color SNAKE_BODY = new Color(0x34, 0xA8, 0x7F);
    private static final Color FOOD = new Color(0xF4, 0x7C, 0x7C);
    private static final Color TEXT = new Color(0xE6, 0xEA, 0xF2);
    private static final Color MUTED_TEXT = new Color(0x8C, 0x97, 0xAB);
    private static final Color ACCENT = new Color(0x7A, 0xA2, 0xF7);

    private final SnakeGame game;
    private final VoicePipeline pipeline;
    private final CommandGrammar grammar;

    private SpottedCommand lastCommand;
    private String status = "Say a command";

    public GamePanel(SnakeGame game, VoicePipeline pipeline, CommandGrammar grammar) {
        this.game = game;
        this.pipeline = pipeline;
        this.grammar = grammar;
        setPreferredSize(
                new Dimension(game.width() * CELL + SIDEBAR, Math.max(game.height() * CELL, 560)));
        setBackground(BACKGROUND);
    }

    public void setLastCommand(SpottedCommand command) {
        this.lastCommand = command;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        drawBoard(g2);
        drawSidebar(g2, game.width() * CELL + PADDING);
    }

    private void drawBoard(Graphics2D g2) {
        int boardWidth = game.width() * CELL;
        int boardHeight = game.height() * CELL;

        g2.setColor(GRID);
        for (int x = 0; x <= game.width(); x++) {
            g2.drawLine(x * CELL, 0, x * CELL, boardHeight);
        }
        for (int y = 0; y <= game.height(); y++) {
            g2.drawLine(0, y * CELL, boardWidth, y * CELL);
        }

        Cell food = game.food();
        if (food != null) {
            g2.setColor(FOOD);
            g2.fillOval(food.x() * CELL + 5, food.y() * CELL + 5, CELL - 10, CELL - 10);
        }

        boolean head = true;
        for (Cell cell : game.body()) {
            g2.setColor(head ? SNAKE_HEAD : SNAKE_BODY);
            g2.fillRoundRect(cell.x() * CELL + 2, cell.y() * CELL + 2, CELL - 4, CELL - 4, 8, 8);
            head = false;
        }

        if (game.state() != GameState.RUNNING) {
            g2.setColor(new Color(0, 0, 0, 170));
            g2.fillRect(0, 0, boardWidth, boardHeight);
            g2.setColor(TEXT);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 32));
            String banner = game.state() == GameState.PAUSED ? "PAUSED" : "GAME OVER";
            int textWidth = g2.getFontMetrics().stringWidth(banner);
            g2.drawString(banner, (boardWidth - textWidth) / 2, boardHeight / 2);

            g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            String hint = game.state() == GameState.PAUSED ? "say \"go\"" : "say \"restart\"";
            int hintWidth = g2.getFontMetrics().stringWidth(hint);
            g2.drawString(hint, (boardWidth - hintWidth) / 2, boardHeight / 2 + 28);
        }
    }

    private void drawSidebar(Graphics2D g2, int x) {
        int y = 34;

        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        g2.setColor(TEXT);
        g2.drawString("Voice Snake", x, y);
        y += 24;

        g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g2.setColor(MUTED_TEXT);
        g2.drawString("offline speech control", x, y);
        y += 30;

        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        g2.setColor(TEXT);
        g2.drawString("Score  " + game.score(), x, y);
        y += 22;
        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        g2.setColor(MUTED_TEXT);
        g2.drawString("tick " + game.tickMillis() + " ms", x, y);
        y += 30;

        y = drawMicMeter(g2, x, y);
        y = drawHeard(g2, x, y);
        y = drawLatency(g2, x, y);
        y = drawRejections(g2, x, y);
        drawVocabulary(g2, x, y);
    }

    private int drawMicMeter(Graphics2D g2, int x, int y) {
        y = sectionTitle(g2, "MICROPHONE", x, y);

        double level = pipeline.detector().lastLevelDb();
        double threshold = pipeline.detector().thresholdDb();
        int barWidth = SIDEBAR - PADDING * 2;
        int barHeight = 12;

        g2.setColor(GRID);
        g2.fillRoundRect(x, y, barWidth, barHeight, 6, 6);

        double filled = clamp01((level + 70) / 70.0);
        g2.setColor(pipeline.detector().isSpeaking() ? SNAKE_HEAD : ACCENT.darker());
        g2.fillRoundRect(x, y, (int) (barWidth * filled), barHeight, 6, 6);

        int thresholdX = x + (int) (barWidth * clamp01((threshold + 70) / 70.0));
        g2.setColor(FOOD);
        g2.setStroke(new BasicStroke(2f));
        g2.drawLine(thresholdX, y - 3, thresholdX, y + barHeight + 3);

        y += barHeight + 16;
        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        g2.setColor(MUTED_TEXT);
        g2.drawString(String.format("level %6.1f dB", level), x, y);
        y += 14;
        g2.drawString(String.format("gate  %6.1f dB", threshold), x, y);
        y += 14;
        g2.setColor(pipeline.detector().isSpeaking() ? SNAKE_HEAD : MUTED_TEXT);
        g2.drawString(pipeline.detector().isSpeaking() ? "VAD   speech" : "VAD   silence", x, y);
        return y + 26;
    }

    private int drawHeard(Graphics2D g2, int x, int y) {
        y = sectionTitle(g2, "RECOGNISED", x, y);

        g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, 14));
        g2.setColor(ACCENT);
        String heard = pipeline.lastHeard();
        g2.drawString(heard.isBlank() ? "—" : truncate(heard, 26), x, y);
        y += 20;

        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        g2.setColor(MUTED_TEXT);
        if (lastCommand != null) {
            String confidence =
                    Double.isNaN(lastCommand.confidence())
                            ? "partial"
                            : String.format("%.2f", lastCommand.confidence());
            g2.drawString("accepted " + lastCommand.command() + " (" + confidence + ")", x, y);
        } else {
            g2.drawString(status, x, y);
        }
        return y + 26;
    }

    private int drawLatency(Graphics2D g2, int x, int y) {
        y = sectionTitle(g2, "LATENCY", x, y);
        LatencyTracker response = pipeline.responseLatency();
        LatencyTracker onset = pipeline.onsetLatency();

        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        g2.setColor(MUTED_TEXT);
        g2.drawString(String.format("last     %4d ms", response.last()), x, y);
        y += 14;
        g2.drawString(String.format("mean     %4.0f ms", response.mean()), x, y);
        y += 14;
        g2.drawString(String.format("p95      %4d ms", response.percentile(95)), x, y);
        y += 14;
        g2.drawString(String.format("onset    %4.0f ms", onset.mean()), x, y);
        y += 14;
        g2.drawString(String.format("samples  %4d", response.count()), x, y);
        return y + 26;
    }

    private int drawRejections(Graphics2D g2, int x, int y) {
        y = sectionTitle(g2, "KEYWORD SPOTTING", x, y);
        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        g2.setColor(MUTED_TEXT);
        g2.drawString("rejected out-of-vocab  " + pipeline.spotter().rejectedUnknown(), x, y);
        y += 14;
        g2.drawString("rejected low conf      " + pipeline.spotter().rejectedLowConfidence(), x, y);
        y += 14;
        g2.drawString("rejected duplicate     " + pipeline.spotter().rejectedDuplicate(), x, y);
        return y + 26;
    }

    private void drawVocabulary(Graphics2D g2, int x, int y) {
        y = sectionTitle(g2, "VOCABULARY", x, y);
        g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        g2.setColor(MUTED_TEXT);

        StringBuilder line = new StringBuilder();
        for (String word : grammar.words()) {
            if (line.length() + word.length() > 30) {
                g2.drawString(line.toString(), x, y);
                y += 14;
                line.setLength(0);
            }
            line.append(word).append(' ');
        }
        if (line.length() > 0) {
            g2.drawString(line.toString(), x, y);
        }
    }

    private int sectionTitle(Graphics2D g2, String title, int x, int y) {
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        g2.setColor(ACCENT);
        g2.drawString(title, x, y);
        return y + 18;
    }

    private static double clamp01(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private static String truncate(String text, int limit) {
        return text.length() <= limit ? text : text.substring(text.length() - limit);
    }
}
