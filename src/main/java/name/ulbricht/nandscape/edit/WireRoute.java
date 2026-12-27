package name.ulbricht.nandscape.edit;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Point;

/// The path of a wire on the board: a list of points with every segment horizontal or vertical.
public final class WireRoute {

    /// What an end of a path is; it decides from which side the path arrives there.
    public enum End {

        /// A pad, which is reached horizontally.
        PAD,

        /// A junction or a free point, which is reached from any side.
        FREE;

        /// Returns what a wire is connected to.
        ///
        /// @param endpoint the pin or junction
        /// @return the kind of the end
        public static End of(final Endpoint endpoint) {
            return endpoint instanceof Endpoint.PinEnd ? PAD : FREE;
        }
    }

    private WireRoute() {
    }

    /// Lays an orthogonal path through points. Where two points are not in a row or column, a corner is added:
    /// between two pads the path runs as a Z with its vertical segment in the middle (or, back to the left, around
    /// with its horizontal segment halfway between the rows), into a pad it arrives
    /// horizontally, and elsewhere it first runs horizontally.
    ///
    /// @param from    the start
    /// @param fromEnd what the start is
    /// @param corners the points to pass on the way
    /// @param to      the end
    /// @param toEnd   what the end is
    /// @return the path from `from` to `to` without points that lie in the middle of a straight run
    public static List<Point> between(final Point from, final End fromEnd, final List<Point> corners, final Point to,
            final End toEnd) {
        final var path = new ArrayList<Point>();
        path.add(from);
        for (final var corner : corners) {
            addTurn(path, corner, false);
        }
        if (corners.isEmpty() && fromEnd == End.PAD && toEnd == End.PAD) {
            addTurnsBetweenPads(path, to);
        } else {
            addTurn(path, to, toEnd == End.PAD);
        }
        return simplify(path);
    }

    /// Continues a path to a point, around one corner if the point is not straight ahead.
    private static void addTurn(final List<Point> path, final Point to, final boolean arriveHorizontally) {
        final var from = path.getLast();
        if (!isStraight(from, to)) {
            path.add(arriveHorizontally ? new Point(from.x(), to.y()) : new Point(to.x(), from.y()));
        }
        path.add(to);
    }

    /// Continues a path from a pad to another pad, leaving and entering horizontally.
    private static void addTurnsBetweenPads(final List<Point> path, final Point to) {
        final var from = path.getLast();
        if (!isStraight(from, to)) {
            if (to.x() <= from.x()) {
                // back to the left: turn halfway between the rows
                final var row = from.y() + (to.y() - from.y()) / 2;
                path.add(new Point(from.x() + 1, from.y()));
                path.add(new Point(from.x() + 1, row));
                path.add(new Point(to.x() - 1, row));
                path.add(new Point(to.x() - 1, to.y()));
            } else {
                final var middle = Math.floorDiv(from.x() + to.x(), 2);
                path.add(new Point(middle, from.y()));
                path.add(new Point(middle, to.y()));
            }
        }
        path.add(to);
    }

    private static boolean isStraight(final Point a, final Point b) {
        return a.x() == b.x() || a.y() == b.y();
    }

    /// Leaves out repeated points and those in the middle of a straight run.
    private static List<Point> simplify(final List<Point> path) {
        final var result = new ArrayList<Point>();
        for (final var point : path) {
            if (!result.isEmpty() && result.getLast().equals(point)) {
                continue;
            }
            if (result.size() >= 2) {
                final var a = result.get(result.size() - 2);
                final var b = result.getLast();
                if (a.x() == b.x() && b.x() == point.x() || a.y() == b.y() && b.y() == point.y()) {
                    result.removeLast();
                }
            }
            result.add(point);
        }
        return result;
    }

    /// Returns how far a point is from a path.
    ///
    /// @param route the path
    /// @param x     the column of the point
    /// @param y     the row of the point
    /// @return the distance from the nearest segment; [Double#MAX_VALUE] for a path without segments
    static double distance(final List<Point> route, final double x, final double y) {
        var distance = Double.MAX_VALUE;
        for (var index = 1; index < route.size(); index++) {
            distance = Math.min(distance, distance(route.get(index - 1), route.get(index), x, y));
        }
        return distance;
    }

    /// Finds the segment of a path that is nearest to a point.
    ///
    /// @param route the path
    /// @param x     the column of the point
    /// @param y     the row of the point
    /// @return the index of the point at which the first of the nearest segments ends
    static int nearestSegment(final List<Point> route, final double x, final double y) {
        var nearest = 1;
        var best = Double.MAX_VALUE;
        for (var index = 1; index < route.size(); index++) {
            final var distance = distance(route.get(index - 1), route.get(index), x, y);
            if (distance < best) {
                best = distance;
                nearest = index;
            }
        }
        return nearest;
    }

    private static double distance(final Point a, final Point b, final double x, final double y) {
        final var nearestX = Math.clamp(x, Math.min(a.x(), b.x()), Math.max(a.x(), b.x()));
        final var nearestY = Math.clamp(y, Math.min(a.y(), b.y()), Math.max(a.y(), b.y()));
        return Math.hypot(x - nearestX, y - nearestY);
    }
}
