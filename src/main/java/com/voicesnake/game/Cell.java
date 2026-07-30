package com.voicesnake.game;

/** Grid coordinate. */
public record Cell(int x, int y) {

    public Cell translate(Direction direction) {
        return new Cell(x + direction.dx, y + direction.dy);
    }
}
