package name.ulbricht.nandscape.view;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.PrimitiveType;

/// Draws the components that light up: LEDs, traffic lights, seven-segment displays and dot matrices. What is lit has a
/// glow around it, what is off is a dark tone of its color.
final class LampPainter {

    private static final double GLOW = 0.3;

    private final BoardPen pen;
    private final GraphicsContext g;
    private final Signals signals;

    LampPainter(final BoardPen pen, final Signals signals) {
        this.pen = pen;
        this.g = pen.graphics();
        this.signals = signals;
    }

    void drawLed(final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var on = this.signals.isHigh(component, "A");
        final var color = colorOf(component);
        this.pen.lead(x, y + 1, x + 0.9, y + 1);
        final var radius = this.pen.length(0.9);
        final var centerX = this.pen.x(x + 1.9);
        final var centerY = this.pen.y(y + 1);
        this.g.setStroke(this.pen.color(BoardColor.SILKSCREEN));
        this.g.setLineWidth(1);
        this.pen.strokeCircle(centerX, centerY, radius * 1.2);
        if (on) {
            this.g.setFill(BoardColor.translucent(color, GLOW));
            this.pen.fillCircle(centerX, centerY, radius * 1.8);
        }
        this.g.setFill(on ? color : BoardColor.dimmed(color, 0.35));
        this.pen.fillCircle(centerX, centerY, radius);
        this.g.setStroke(BoardColor.black(0.4));
        this.g.setLineWidth(1);
        this.pen.strokeCircle(centerX, centerY, radius);
        this.g.setFill(BoardColor.white(on ? 0.75 : 0.25));
        this.pen.fillCircle(centerX - 0.3 * radius, centerY - 0.4 * radius, 0.35 * radius);
        // beside the LED, where no wire ever is: above it, the designator would look like the one of an LED above
        this.pen.designatorAt(component, x + 3.3, y + 1, TextAlignment.LEFT);
    }

    /// Draws lamps one above the other in a dark housing, each with a hood, lit while its input is 1.
    void drawTrafficLight(final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var lamps = PrimitiveType.TRAFFIC_LIGHT.inputs(Footprint.lamps(component));
        for (var index = 0; index < lamps.size(); index++) {
            this.pen.lead(x, y + 1 + 2 * index, x + 1, y + 1 + 2 * index);
        }
        this.pen.molded(x + 1, y + 0.1, 3, 2 * lamps.size() - 0.2, 0.5, this.pen.color(BoardColor.CHIP));
        for (var index = 0; index < lamps.size(); index++) {
            final var pin = lamps.get(index);
            final var color = this.pen.color(switch (pin) {
                case "R" -> BoardColor.RED;
                case "Y" -> BoardColor.YELLOW;
                default -> BoardColor.GREEN;
            });
            drawLamp(this.pen.x(x + 2.5), this.pen.y(y + 1 + 2 * index), color, this.signals.isHigh(component, pin));
        }
        this.pen.designatorAt(component, x + 4.4, y + 1, TextAlignment.LEFT);
    }

    /// Draws a lamp of a traffic light with its hood; its center is given in pixels.
    private void drawLamp(final double centerX, final double centerY, final Color color, final boolean on) {
        final var radius = this.pen.length(0.72);
        if (on) {
            this.g.setFill(BoardColor.translucent(color, GLOW));
            this.pen.fillCircle(centerX, centerY, radius * 1.6);
        }
        this.g.setFill(on ? color : BoardColor.dimmed(color, 0.3));
        this.pen.fillCircle(centerX, centerY, radius);
        this.g.setFill(BoardColor.white(on ? 0.6 : 0.2));
        this.g.fillOval(centerX - 0.55 * radius, centerY - 0.65 * radius, 0.6 * radius, 0.6 * radius);
        this.g.setStroke(BoardColor.black(0.6));
        this.g.setLineWidth(Math.max(1, this.pen.length(0.12)));
        this.g.strokeArc(centerX - radius * 1.15, centerY - radius * 1.15, 2.3 * radius, 2.3 * radius, 20, 140,
                ArcType.OPEN);
    }

    void drawSevenSegment(final Component component, final Footprint footprint) {
        final var x = component.x();
        final var y = component.y();
        this.pen.leads(component, footprint);
        this.pen.body(x + 1, y, footprint.width() - 1, footprint.height());
        final var left = x + 2.2;
        final var right = x + 4.8;
        final var top = y + 1.2;
        final var middle = y + footprint.height() / 2.0;
        final var bottom = y + footprint.height() - 1.2;
        this.g.setLineCap(StrokeLineCap.ROUND);
        drawSegment(left, top, right, top, this.signals.isHigh(component, "a"));
        drawSegment(right, top, right, middle, this.signals.isHigh(component, "b"));
        drawSegment(right, middle, right, bottom, this.signals.isHigh(component, "c"));
        drawSegment(left, bottom, right, bottom, this.signals.isHigh(component, "d"));
        drawSegment(left, middle, left, bottom, this.signals.isHigh(component, "e"));
        drawSegment(left, top, left, middle, this.signals.isHigh(component, "f"));
        drawSegment(left, middle, right, middle, this.signals.isHigh(component, "g"));
        this.g.setFill(segmentColor(this.signals.isHigh(component, "dp")));
        this.pen.fillCircle(this.pen.x(right + 0.5), this.pen.y(bottom), this.pen.length(0.18));
        this.pen.designatorAbove(component, x + 1, y - BoardPen.DESIGNATOR_GAP);
    }

    private void drawSegment(final double x1, final double y1, final double x2, final double y2, final boolean on) {
        if (on) {
            this.g.setStroke(BoardColor.translucent(this.pen.color(BoardColor.RED), GLOW));
            this.g.setLineWidth(this.pen.length(0.6));
            this.g.strokeLine(this.pen.x(x1), this.pen.y(y1), this.pen.x(x2), this.pen.y(y2));
        }
        this.g.setStroke(segmentColor(on));
        this.g.setLineWidth(this.pen.length(0.3));
        this.g.strokeLine(this.pen.x(x1), this.pen.y(y1), this.pen.x(x2), this.pen.y(y2));
    }

    private Color segmentColor(final boolean on) {
        final var lit = this.pen.color(BoardColor.RED);
        return on ? lit : BoardColor.dimmed(lit, 0.25);
    }

    /// Draws round dots in a dark housing, lit while their row and column are 1 and for a short time after; the left
    /// column is the highest one.
    void drawDotMatrix(final Component component, final Footprint footprint) {
        final var x = component.x();
        final var y = component.y();
        this.pen.leads(component, footprint);
        this.pen.molded(x + 1, y, footprint.width() - 1, footprint.height(), 0.3,
                this.pen.color(BoardColor.CHIP).darker());
        final var columns = Footprint.matrixColumns(component);
        final var rows = Footprint.matrixRows(component);
        final var pitch = Math.min((footprint.width() - 2.0) / columns, (footprint.height() - 1.0) / rows);
        final var left = x + 1 + (footprint.width() - 1 - pitch * columns) / 2.0;
        final var top = y + (footprint.height() - pitch * rows) / 2.0;
        final var color = colorOf(component);
        final var radius = this.pen.length(0.36 * pitch);
        for (var row = 0; row < rows; row++) {
            for (var column = 0; column < columns; column++) {
                final var on = !this.pen.isGlyph() && this.signals.glows(component, row, columns - 1 - column);
                final var centerX = this.pen.x(left + pitch * (column + 0.5));
                final var centerY = this.pen.y(top + pitch * (row + 0.5));
                if (on) {
                    this.g.setFill(BoardColor.translucent(color, GLOW));
                    this.pen.fillCircle(centerX, centerY, radius * 1.5);
                }
                this.g.setFill(on ? color : BoardColor.dimmed(color, 0.25));
                this.pen.fillCircle(centerX, centerY, radius);
            }
        }
        this.pen.designatorAbove(component, x + 1, y - BoardPen.DESIGNATOR_GAP);
    }

    /// Returns the color chosen for an LED or dot matrix.
    private Color colorOf(final Component component) {
        return this.pen.color(switch (component.property("color").orElse("red")) {
            case "green" -> BoardColor.GREEN;
            case "yellow" -> BoardColor.YELLOW;
            default -> BoardColor.RED;
        });
    }
}
