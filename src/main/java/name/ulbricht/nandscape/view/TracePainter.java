package name.ulbricht.nandscape.view;

import java.util.List;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Logic;

/// Draws the wires of a circuit as copper traces and its junctions as vias, colored by the values they carry.
final class TracePainter {

    /// The width of a trace at 0 and at 1, in grid units.
    private static final double TRACE_WIDTH = 0.22;
    /// How much of a corner is cut off, in grid units.
    private static final double CORNER_CUT = 0.6;

    private final BoardPen pen;
    private final GraphicsContext g;
    private final Signals signals;

    TracePainter(final BoardPen pen, final Signals signals) {
        this.pen = pen;
        this.g = pen.graphics();
        this.signals = signals;
    }

    void drawWire(final Wire wire, final List<Point> route) {
        if (this.signals.isSelected(wire) && route.size() >= 2) {
            this.g.setStroke(BoardColor.translucent(this.pen.color(BoardColor.SELECTION), 0.5));
            this.g.setLineWidth(this.pen.length(0.6));
            this.g.setLineDashes();
            strokePath(route);
        }
        drawTrace(route, wire.from());
    }

    /// Draws a trace with the value of a pin or junction at its net.
    void drawTrace(final List<Point> route, final Endpoint end) {
        if (route.size() < 2) {
            return;
        }
        this.g.setLineCap(StrokeLineCap.ROUND);
        this.g.setLineJoin(StrokeLineJoin.ROUND);
        if (this.signals.isOscillating(end)) {
            final var unknown = this.pen.color(BoardColor.UNKNOWN);
            drawUnknown(route, this.signals.isBlinkDim() ? BoardColor.translucent(unknown, 0.3) : unknown);
        } else {
            switch (this.signals.value(end)) {
                case UNKNOWN -> drawUnknown(route, this.pen.color(BoardColor.UNKNOWN));
                case ONE -> drawHigh(route);
                default -> drawLow(route);
            }
        }
    }

    private void drawUnknown(final List<Point> route, final Color color) {
        this.g.setStroke(color);
        this.g.setLineWidth(this.pen.length(0.16));
        this.g.setLineDashes(this.pen.length(0.5), this.pen.length(0.4));
        strokePath(route);
        this.g.setLineDashes();
    }

    /// Draws the glow of the lit copper, then a narrow copper bed under it, then the trace itself, as wide as at 0.
    private void drawHigh(final List<Point> route) {
        final var high = this.pen.color(BoardColor.HIGH);
        this.g.setStroke(BoardColor.translucent(high, 0.22));
        this.g.setLineWidth(this.pen.length(0.65));
        strokePath(route);
        this.g.setStroke(high.deriveColor(0, 1, 0.5, 0.6));
        this.g.setLineWidth(this.pen.length(0.34));
        strokePath(route);
        this.g.setStroke(high);
        this.g.setLineWidth(this.pen.length(TRACE_WIDTH));
        strokePath(route);
    }

    /// Draws copper that stands out a little under the mask: a shadow below, the trace, a light edge on top.
    private void drawLow(final List<Point> route) {
        final var low = this.pen.color(BoardColor.LOW);
        this.g.save();
        this.g.translate(this.pen.length(0.04), this.pen.length(0.06));
        this.g.setStroke(BoardColor.black(0.4));
        this.g.setLineWidth(this.pen.length(TRACE_WIDTH + 0.02));
        strokePath(route);
        this.g.restore();
        this.g.setStroke(low);
        this.g.setLineWidth(this.pen.length(TRACE_WIDTH));
        strokePath(route);
        this.g.save();
        this.g.translate(this.pen.length(-0.02), this.pen.length(-0.03));
        this.g.setStroke(low.deriveColor(0, 0.8, 1.35, 0.55));
        this.g.setLineWidth(this.pen.length(0.07));
        strokePath(route);
        this.g.restore();
    }

    /// Draws the wire the user is drawing.
    void drawPreview(final List<Point> route) {
        if (route.size() >= 2) {
            this.g.setStroke(this.pen.color(BoardColor.SELECTION));
            this.g.setLineWidth(this.pen.length(0.18));
            this.g.setLineDashes(this.pen.length(0.5), this.pen.length(0.35));
            strokePath(route);
            this.g.setLineDashes();
        }
    }

    /// Strokes a path with its corners cut at 45°, like a trace on a board.
    private void strokePath(final List<Point> route) {
        this.g.beginPath();
        this.g.moveTo(this.pen.x(route.getFirst().x()), this.pen.y(route.getFirst().y()));
        for (var index = 1; index < route.size() - 1; index++) {
            final var before = route.get(index - 1);
            final var corner = route.get(index);
            final var after = route.get(index + 1);
            final var cut = Math.min(CORNER_CUT, Math.min(distance(before, corner), distance(corner, after)) / 2);
            lineToNear(corner, before, cut);
            lineToNear(corner, after, cut);
        }
        this.g.lineTo(this.pen.x(route.getLast().x()), this.pen.y(route.getLast().y()));
        this.g.stroke();
    }

    /// Continues the path to the point that lies a distance away from a corner towards another point.
    private void lineToNear(final Point corner, final Point towards, final double distance) {
        final var length = distance(corner, towards);
        this.g.lineTo(this.pen.x(corner.x() + (towards.x() - corner.x()) / length * distance),
                this.pen.y(corner.y() + (towards.y() - corner.y()) / length * distance));
    }

    private static double distance(final Point a, final Point b) {
        return Math.hypot(b.x() - a.x(), b.y() - a.y());
    }

    /// Draws a junction as a via.
    void drawVia(final Junction junction, final Point at) {
        final var radius = this.pen.length(0.42);
        final var x = this.pen.x(at.x());
        final var y = this.pen.y(at.y());
        this.g.setFill(colorOf(this.signals.value(new Endpoint.JunctionEnd(junction.id()))));
        this.pen.fillCircle(x, y, radius);
        this.g.setFill(this.pen.color(BoardColor.BOARD).darker().darker());
        this.pen.fillCircle(x, y, radius / 2.5);
        if (this.signals.isSelected(junction.id())) {
            this.g.setStroke(this.pen.color(BoardColor.SELECTION));
            this.g.setLineWidth(1.5);
            this.g.setLineDashes(3, 3);
            this.pen.strokeCircle(x, y, 1.5 * radius);
            this.g.setLineDashes();
        }
    }

    private Color colorOf(final Logic value) {
        return this.pen.color(switch (value) {
            case ONE -> BoardColor.HIGH;
            case ZERO -> BoardColor.LOW;
            case UNKNOWN -> BoardColor.UNKNOWN;
        });
    }
}
