package name.ulbricht.nandscape.model;

/// A position on the grid, in grid units.
///
/// @param x the column
/// @param y the row
public record Point(int x, int y) {

    /// Returns the point a distance away.
    ///
    /// @param dx the columns to move
    /// @param dy the rows to move
    /// @return the moved point
    public Point movedBy(final int dx, final int dy) {
        return new Point(this.x + dx, this.y + dy);
    }
}
