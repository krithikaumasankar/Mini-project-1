package com.voicesnake.game;

import com.voicesnake.voice.GameCommand;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Snake rules, with no rendering, timing or audio attached.
 *
 * <p>Two rules are tuned specifically for voice control. Edges wrap instead of killing the player,
 * because a spoken turn arrives a few hundred milliseconds after the player decides to make it and
 * an unforgiving wall would make the game feel broken rather than difficult. The tick interval is
 * adjustable at runtime so the player can trade reaction time for difficulty.
 */
public final class SnakeGame {

    public static final int DEFAULT_TICK_MILLIS = 320;
    private static final int MIN_TICK_MILLIS = 120;
    private static final int MAX_TICK_MILLIS = 600;
    private static final int TICK_STEP_MILLIS = 40;

    private final int width;
    private final int height;
    private final Random random;

    private final Deque<Cell> body = new ArrayDeque<>();
    private Direction direction;
    private Direction queuedDirection;
    private Cell food;
    private GameState state;
    private int score;
    private int tickMillis = DEFAULT_TICK_MILLIS;

    public SnakeGame(int width, int height) {
        this(width, height, new Random());
    }

    public SnakeGame(int width, int height, Random random) {
        this.width = width;
        this.height = height;
        this.random = random;
        reset();
    }

    public void reset() {
        body.clear();
        int cx = width / 2;
        int cy = height / 2;
        body.addFirst(new Cell(cx, cy));
        body.addLast(new Cell(cx - 1, cy));
        body.addLast(new Cell(cx - 2, cy));
        direction = Direction.RIGHT;
        queuedDirection = null;
        state = GameState.RUNNING;
        score = 0;
        tickMillis = DEFAULT_TICK_MILLIS;
        placeFood();
    }

    /**
     * Applies a spoken command.
     *
     * <p>Turns are queued rather than applied immediately: two commands can easily land between two
     * ticks, and letting the second overwrite the first mid-tick would let the snake reverse into
     * itself.
     */
    public void apply(GameCommand command) {
        switch (command) {
            case UP -> turn(Direction.UP);
            case DOWN -> turn(Direction.DOWN);
            case LEFT -> turn(Direction.LEFT);
            case RIGHT -> turn(Direction.RIGHT);
            case FASTER -> tickMillis = Math.max(MIN_TICK_MILLIS, tickMillis - TICK_STEP_MILLIS);
            case SLOWER -> tickMillis = Math.min(MAX_TICK_MILLIS, tickMillis + TICK_STEP_MILLIS);
            case PAUSE -> {
                if (state == GameState.RUNNING) {
                    state = GameState.PAUSED;
                }
            }
            case RESUME -> {
                if (state == GameState.PAUSED) {
                    state = GameState.RUNNING;
                }
            }
            case RESTART -> reset();
            case QUIT -> state = GameState.GAME_OVER;
        }
    }

    private void turn(Direction requested) {
        if (state == GameState.GAME_OVER) {
            return;
        }
        if (state == GameState.PAUSED) {
            state = GameState.RUNNING;
        }
        if (requested.isOpposite(direction)) {
            return;
        }
        queuedDirection = requested;
    }

    /** Advances the simulation by one step. */
    public void tick() {
        if (state != GameState.RUNNING) {
            return;
        }
        if (queuedDirection != null) {
            direction = queuedDirection;
            queuedDirection = null;
        }

        Cell head = wrap(body.peekFirst().translate(direction));
        if (body.contains(head)) {
            state = GameState.GAME_OVER;
            return;
        }

        body.addFirst(head);
        if (head.equals(food)) {
            score++;
            placeFood();
        } else {
            body.removeLast();
        }
    }

    private Cell wrap(Cell cell) {
        return new Cell(
                Math.floorMod(cell.x(), width), Math.floorMod(cell.y(), height));
    }

    private void placeFood() {
        Set<Cell> occupied = new HashSet<>(body);
        if (occupied.size() >= width * height) {
            food = null;
            state = GameState.GAME_OVER;
            return;
        }
        Cell candidate;
        do {
            candidate = new Cell(random.nextInt(width), random.nextInt(height));
        } while (occupied.contains(candidate));
        food = candidate;
    }

    public List<Cell> body() {
        return List.copyOf(body);
    }

    public Cell head() {
        return body.peekFirst();
    }

    public Cell food() {
        return food;
    }

    public Direction direction() {
        return direction;
    }

    public GameState state() {
        return state;
    }

    public int score() {
        return score;
    }

    public int tickMillis() {
        return tickMillis;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }
}
