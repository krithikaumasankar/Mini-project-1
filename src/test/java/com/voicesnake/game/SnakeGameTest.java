package com.voicesnake.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.voicesnake.voice.GameCommand;
import java.util.Random;
import org.junit.jupiter.api.Test;

class SnakeGameTest {

    private SnakeGame newGame() {
        return new SnakeGame(10, 10, new Random(42));
    }

    @Test
    void startsRunningAndMovingRight() {
        SnakeGame game = newGame();
        assertEquals(GameState.RUNNING, game.state());
        assertEquals(Direction.RIGHT, game.direction());
        assertEquals(3, game.body().size());
    }

    @Test
    void tickMovesTheHeadOneCell() {
        SnakeGame game = newGame();
        Cell before = game.head();
        game.tick();
        assertEquals(new Cell(before.x() + 1, before.y()), game.head());
    }

    @Test
    void aSpokenTurnTakesEffectOnTheNextTick() {
        SnakeGame game = newGame();
        Cell before = game.head();
        game.apply(GameCommand.UP);

        assertEquals(before, game.head(), "the turn is queued, not applied instantly");
        game.tick();
        assertEquals(new Cell(before.x(), before.y() - 1), game.head());
        assertEquals(Direction.UP, game.direction());
    }

    @Test
    void reversingIntoItselfIsIgnored() {
        SnakeGame game = newGame();
        game.apply(GameCommand.LEFT);
        game.tick();
        assertEquals(Direction.RIGHT, game.direction());
    }

    @Test
    void lateSecondCommandDoesNotLetTheSnakeReverse() {
        SnakeGame game = newGame();
        game.apply(GameCommand.UP);
        game.apply(GameCommand.DOWN);
        game.tick();
        // UP was queued but never became the live direction, so DOWN is legal and wins.
        assertEquals(Direction.DOWN, game.direction());
    }

    @Test
    void edgesWrapInsteadOfEndingTheGame() {
        SnakeGame game = new SnakeGame(5, 5, new Random(1));
        for (int i = 0; i < 12; i++) {
            game.tick();
        }
        assertEquals(GameState.RUNNING, game.state());
        assertTrue(game.head().x() >= 0 && game.head().x() < 5);
    }

    @Test
    void pauseAndResumeStopAndStartTheSimulation() {
        SnakeGame game = newGame();
        game.apply(GameCommand.PAUSE);
        Cell frozen = game.head();
        game.tick();
        assertEquals(frozen, game.head());
        assertEquals(GameState.PAUSED, game.state());

        game.apply(GameCommand.RESUME);
        game.tick();
        assertNotEquals(frozen, game.head());
    }

    @Test
    void aTurnAlsoUnpausesSoThePlayerNeverGetsStuck() {
        SnakeGame game = newGame();
        game.apply(GameCommand.PAUSE);
        game.apply(GameCommand.UP);
        assertEquals(GameState.RUNNING, game.state());
    }

    @Test
    void speedCommandsAdjustTheTickIntervalWithinBounds() {
        SnakeGame game = newGame();
        int base = game.tickMillis();

        game.apply(GameCommand.FASTER);
        assertTrue(game.tickMillis() < base);

        for (int i = 0; i < 50; i++) {
            game.apply(GameCommand.FASTER);
        }
        assertTrue(game.tickMillis() >= 120, "never faster than the reaction floor");

        for (int i = 0; i < 50; i++) {
            game.apply(GameCommand.SLOWER);
        }
        assertTrue(game.tickMillis() <= 600);
    }

    @Test
    void eatingFoodGrowsTheSnakeAndScores() {
        SnakeGame game = new SnakeGame(6, 6, new Random(7));
        int guard = 0;
        while (game.score() == 0 && guard++ < 500) {
            steerTowardsFood(game);
            game.tick();
        }

        assertEquals(1, game.score());
        assertEquals(4, game.body().size());
    }

    @Test
    void restartClearsScoreAndState() {
        SnakeGame game = newGame();
        game.apply(GameCommand.QUIT);
        assertEquals(GameState.GAME_OVER, game.state());

        game.apply(GameCommand.RESTART);
        assertEquals(GameState.RUNNING, game.state());
        assertEquals(0, game.score());
    }

    private void steerTowardsFood(SnakeGame game) {
        Cell head = game.head();
        Cell food = game.food();
        if (food == null) {
            return;
        }
        if (food.y() != head.y()) {
            game.apply(food.y() < head.y() ? GameCommand.UP : GameCommand.DOWN);
        } else if (food.x() != head.x()) {
            game.apply(food.x() < head.x() ? GameCommand.LEFT : GameCommand.RIGHT);
        }
    }
}
