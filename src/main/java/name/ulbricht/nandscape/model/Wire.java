package name.ulbricht.nandscape.model;

import java.util.List;

/// An orthogonal connection between two endpoints.
///
/// @param from   the first end
/// @param to     the second end
/// @param points the corners between the ends, in order
public record Wire(Endpoint from, Endpoint to, List<Point> points) {

    /// Copies the corners.
    public Wire {
        points = List.copyOf(points);
    }

    /// Creates a wire without corners.
    ///
    /// @param from the first end, as written in a file
    /// @param to   the second end, as written in a file
    /// @return the wire
    public static Wire of(final String from, final String to) {
        return new Wire(Endpoint.parse(from), Endpoint.parse(to), List.of());
    }
}
