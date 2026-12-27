package name.ulbricht.nandscape.view;

/// Where the grid of the board lies on the canvas.
///
/// @param offsetX the pixel of column 0
/// @param offsetY the pixel of row 0
/// @param scale   the pixels per grid unit
record Projection(double offsetX, double offsetY, double scale) {

    /// Converts a column to a pixel.
    double x(final double column) {
        return this.offsetX + column * this.scale;
    }

    /// Converts a row to a pixel.
    double y(final double row) {
        return this.offsetY + row * this.scale;
    }

    /// Converts a pixel to a column.
    double column(final double x) {
        return (x - this.offsetX) / this.scale;
    }

    /// Converts a pixel to a row.
    double row(final double y) {
        return (y - this.offsetY) / this.scale;
    }

    /// Returns the projection of a grid that begins at another place of this one.
    Projection movedBy(final int columns, final int rows) {
        return new Projection(this.offsetX + columns * this.scale, this.offsetY + rows * this.scale, this.scale);
    }
}
