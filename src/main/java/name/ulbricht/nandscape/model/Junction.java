package name.ulbricht.nandscape.model;

/// A point where wires meet.
///
/// @param id the id, unique among the components and junctions of its circuit
/// @param x  the column, in grid units
/// @param y  the row, in grid units
public record Junction(String id, int x, int y) {

    /// Returns a copy at another place.
    ///
    /// @param dx the columns to move
    /// @param dy the rows to move
    /// @return the copy
    public Junction movedBy(final int dx, final int dy) {
        return new Junction(this.id, this.x + dx, this.y + dy);
    }

    /// Returns where the junction is.
    ///
    /// @return its grid point
    public Point position() {
        return new Point(this.x, this.y);
    }
}
