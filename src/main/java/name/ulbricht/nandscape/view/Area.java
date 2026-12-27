package name.ulbricht.nandscape.view;

/// A rectangle on the board, in grid units.
record Area(double left, double top, double right, double bottom) {

    /// The area that contains nothing, to start collecting from.
    static final Area EMPTY = new Area(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE);

    boolean isEmpty() {
        return this.left > this.right;
    }

    double width() {
        return this.right - this.left;
    }

    double height() {
        return this.bottom - this.top;
    }

    /// Returns the smallest area that contains this one and a point.
    Area with(final double x, final double y) {
        return with(x, y, x, y);
    }

    /// Returns the smallest area that contains this one and another rectangle.
    Area with(final double otherLeft, final double otherTop, final double otherRight, final double otherBottom) {
        return new Area(Math.min(this.left, otherLeft), Math.min(this.top, otherTop),
                Math.max(this.right, otherRight), Math.max(this.bottom, otherBottom));
    }

    /// Returns the area with a margin on every side.
    Area grownBy(final double margin) {
        return new Area(this.left - margin, this.top - margin, this.right + margin, this.bottom + margin);
    }
}
