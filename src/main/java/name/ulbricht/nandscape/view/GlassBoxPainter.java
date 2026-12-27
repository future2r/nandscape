package name.ulbricht.nandscape.view;

import java.util.List;
import java.util.Locale;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.edit.WireRoute;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.PrimitiveType;

/// Draws an open glass box like an EPROM with a quartz window: package, gold window rim, the inside on a darker
/// board, the pins as gold bond pads on the frame where the outer traces end.
final class GlassBoxPainter {

    /// How far the window is away from the pads on both sides.
    private static final double WINDOW_INSET = 1.2;
    private static final double WINDOW_RADIUS = 0.25;
    /// How far the package is away from the pads on both sides.
    private static final double PACKAGE_INSET = 0.6;
    private static final double PACKAGE_RADIUS = 0.4;

    private final BoardPen pen;
    private final GraphicsContext g;
    private final Signals signals;
    private final GlassBox box;
    /// The upper left corner of the frame on the board.
    private final Point at;
    private final double windowLeft;
    private final double windowWidth;

    /// Prepares to draw a glass box.
    ///
    /// @param pen     the pen for the board
    /// @param signals what the circuit around the box shows
    /// @param box     the glass box
    /// @param at      the upper left corner of its frame on the board
    GlassBoxPainter(final BoardPen pen, final Signals signals, final GlassBox box, final Point at) {
        this.pen = pen;
        this.g = pen.graphics();
        this.signals = signals.inside(box.chip());
        this.box = box;
        this.at = at;
        this.windowLeft = at.x() + WINDOW_INSET;
        this.windowWidth = box.width() - 2 * WINDOW_INSET;
    }

    void draw() {
        drawPackage();
        drawLabel();
        this.g.save();
        this.g.beginPath();
        this.g.rect(this.pen.x(this.windowLeft), this.pen.y(this.at.y()), this.pen.length(this.windowWidth),
                this.pen.length(this.box.height()));
        this.g.clip();
        drawGrid();
        drawInside();
        this.g.restore();
        this.g.setStroke(this.pen.color(BoardColor.GOLD));
        this.g.setLineWidth(Math.max(1, this.pen.length(0.12)));
        this.g.strokeRoundRect(this.pen.x(this.windowLeft), this.pen.y(this.at.y()),
                this.pen.length(this.windowWidth), this.pen.length(this.box.height()),
                this.pen.length(2 * WINDOW_RADIUS), this.pen.length(2 * WINDOW_RADIUS));
        this.box.footprint().pads().forEach(this::drawBondPad);
    }

    private void drawPackage() {
        final var x = this.at.x();
        final var y = this.at.y();
        final var width = this.pen.length(this.box.width() - 2 * PACKAGE_INSET);
        final var height = this.pen.length(this.box.height() + 2 * GlassBox.OVERHANG);
        final var arc = this.pen.length(2 * PACKAGE_RADIUS);
        this.g.setFill(BoardColor.black(0.35));
        this.g.fillRoundRect(this.pen.x(x + 0.8), this.pen.y(y - 0.4), width, height, arc, arc);
        this.g.setFill(this.pen.color(BoardColor.CHIP));
        this.g.fillRoundRect(this.pen.x(x + PACKAGE_INSET), this.pen.y(y - GlassBox.OVERHANG), width, height, arc,
                arc);
        this.g.setFill(this.pen.color(BoardColor.GLASS_BOX_BOARD));
        this.g.fillRoundRect(this.pen.x(this.windowLeft), this.pen.y(y), this.pen.length(this.windowWidth),
                this.pen.length(this.box.height()), this.pen.length(2 * WINDOW_RADIUS),
                this.pen.length(2 * WINDOW_RADIUS));
    }

    /// Draws the tab above the frame with the designator and the name of the circuit.
    private void drawLabel() {
        final var x = this.at.x();
        final var y = this.at.y();
        final var label = "▾ " + Messages.format("board.glassBox", this.box.chip().id().toUpperCase(Locale.ROOT),
                this.box.inside().circuit().name());
        final var arc = this.pen.length(0.4);
        this.g.setFill(this.pen.color(BoardColor.CHIP));
        this.g.fillRoundRect(this.pen.x(x + PACKAGE_INSET), this.pen.y(y - GlassBox.TAB_HEIGHT),
                this.pen.length(label.length() * 0.48 + 1), this.pen.length(1.6), arc, arc);
        this.pen.text(label, x + 1.1, y - 1.6, 0.75, BoardColor.GOLD, TextAlignment.LEFT, BoardFont.SEMI_BOLD);
    }

    private void drawGrid() {
        final var size = Math.max(1, this.pen.projection().scale() / 12);
        this.g.setFill(this.pen.color(BoardColor.BOARD));
        for (var x = Math.ceil(this.windowLeft); x <= this.windowLeft + this.windowWidth; x++) {
            for (var y = this.at.y(); y <= this.at.y() + this.box.height(); y++) {
                this.g.fillRect(this.pen.x(x) - size / 2, this.pen.y(y) - size / 2, size, size);
            }
        }
    }

    private void drawInside() {
        final var inside = this.box.inside();
        final var circuit = inside.circuit();
        circuit.components().stream().filter(Component::isPin).forEach(this::drawBondTrace);
        final var origin = this.box.origin(this.at);
        final var insidePen = this.pen.movedBy(origin.x(), origin.y());
        final var traces = new TracePainter(insidePen, this.signals);
        circuit.wires().forEach(wire -> traces.drawWire(wire, inside.route(wire)));
        circuit.junctions().forEach(junction -> traces.drawVia(junction, junction.position()));
        final var components = new ComponentPainter(insidePen, this.signals);
        circuit.components().stream().filter(component -> !component.isPin())
                .forEach(component -> components.draw(inside, component));
    }

    /// Draws the trace from the bond pad of a pin to where the pin is inside.
    private void drawBondTrace(final Component pin) {
        final var input = pin.is(PrimitiveType.INPUT_PIN);
        final var end = new Endpoint.PinEnd(pin.id(), input ? "Y" : "A");
        final var pad = this.box.footprint().pad(Circuit.pinName(pin));
        final var inner = this.box.inside().position(end);
        if (pad.isEmpty() || inner.isEmpty()) {
            return;
        }
        final var origin = this.box.origin(this.at);
        final var target = inner.get().movedBy(origin.x(), origin.y());
        final var bondX = input ? this.at.x() + 1 : this.at.x() + this.box.width() - 1;
        final var bond = new Point(bondX, this.at.y() + pad.get().y());
        final var route = input
                ? WireRoute.between(bond, WireRoute.End.PAD, List.of(), target, WireRoute.End.FREE)
                : WireRoute.between(target, WireRoute.End.FREE, List.of(), bond, WireRoute.End.PAD);
        new TracePainter(this.pen, this.signals).drawTrace(route, end);
    }

    /// Draws the bond pad where the outer trace of a pin ends, with the name of the pin.
    private void drawBondPad(final Footprint.Pad pad) {
        final var y = this.at.y() + pad.y();
        final var padX = pad.output() ? this.at.x() + this.box.width() : this.at.x();
        final var bondX = pad.output() ? this.windowLeft + this.windowWidth : this.windowLeft;
        this.pen.lead(padX, y, bondX, y);
        final var half = 0.35;
        this.g.setFill(this.pen.color(BoardColor.GOLD));
        this.g.fillRect(this.pen.x(bondX - half), this.pen.y(y - half), this.pen.length(2 * half),
                this.pen.length(2 * half));
        this.pen.text(pad.pin(), pad.output() ? bondX - 0.6 : bondX + 0.6, y - 0.6, 0.6, BoardColor.GOLD,
                pad.output() ? TextAlignment.RIGHT : TextAlignment.LEFT, BoardFont.MEDIUM);
    }
}
