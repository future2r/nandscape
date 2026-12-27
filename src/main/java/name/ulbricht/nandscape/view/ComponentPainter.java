package name.ulbricht.nandscape.view;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.PrimitiveType;

/// Draws the components of a circuit with their pads and the frame around selected ones.
final class ComponentPainter {

    /// The square wave on the clock, as points relative to its corner.
    private static final double[][] SQUARE_WAVE =
        {{1.2, 1.8}, {1.2, 1.0}, {2.0, 1.0}, {2.0, 1.8}, {2.8, 1.8}, {2.8, 1.0}, {3.4, 1.0}};
    private static final double SELECTION_MARGIN = 0.3;
    /// The size of the squares at the corners of the selection, in pixels.
    private static final double SELECTION_HANDLE = 5;

    private final BoardPen pen;
    private final GraphicsContext g;
    private final Signals signals;
    private final ChipPainter chips;
    private final LampPainter lamps;

    ComponentPainter(final BoardPen pen, final Signals signals) {
        this.pen = pen;
        this.g = pen.graphics();
        this.signals = signals;
        this.chips = new ChipPainter(pen);
        this.lamps = new LampPainter(pen, signals);
    }

    /// Draws a component.
    ///
    /// @param editor    the editor of its circuit
    /// @param component the component, at its place on the board
    void draw(final Editor editor, final Component component) {
        final var footprint = editor.footprint(component);
        final var type = component.primitive();
        if (type.isPresent()) {
            drawPrimitive(component, footprint, type.get());
        } else {
            this.chips.drawChip(component, footprint, editor.definition(component).map(c -> c.name()).orElse("?"));
        }
        // the leads of a through-hole chip end in round solder joints
        final var joints = type.isEmpty() || type.get() == PrimitiveType.ROM;
        for (final var pad : footprint.pads()) {
            drawPad(component, pad, joints);
        }
        if (this.signals.isSelected(component.id())) {
            // the frame of a gate includes its designator
            final var above = type.filter(PrimitiveType::isGate).isPresent() ? 1 : 0;
            drawSelection(component.x(), component.y() - above, footprint.width(), footprint.height() + above);
        }
    }

    private void drawPrimitive(final Component component, final Footprint footprint, final PrimitiveType type) {
        switch (type) {
            case NOT, AND, OR, NAND, NOR, XOR -> this.chips.drawGate(component, footprint, type);
            case SWITCH -> drawSwitch(component);
            case BUTTON -> drawButton(component);
            case CLOCK -> drawClock(component);
            case CONSTANT -> drawConstant(component);
            case LED -> this.lamps.drawLed(component);
            case SEVEN_SEGMENT -> this.lamps.drawSevenSegment(component, footprint);
            case INPUT_PIN -> drawInputPin(component);
            case OUTPUT_PIN -> drawOutputPin(component);
            case NOTE -> drawNote(component, footprint);
            case PROBE -> drawProbe(component);
            case TRAFFIC_LIGHT -> this.lamps.drawTrafficLight(component);
            case POWER_ON_RESET -> this.chips.drawPowerOnReset(component);
            case ROM -> this.chips.drawChip(component, footprint, Messages.format("board.rom",
                    1 << Footprint.addressBits(component), Footprint.dataBits(component)));
            case DOT_MATRIX -> this.lamps.drawDotMatrix(component, footprint);
            default -> throw new IllegalStateException(type.name());
        }
    }

    private void drawSwitch(final Component component) {
        final var x = component.x();
        final var y = component.y();
        this.pen.lead(x + 3, y + 1, x + 4, y + 1);
        this.pen.body(x, y + 0.2, 3, 1.6);
        final var corner = this.pen.length(0.2);
        this.g.setFill(this.pen.color(BoardColor.CHIP).interpolate(Color.BLACK, 0.5));
        this.g.fillRoundRect(this.pen.x(x + 0.25), this.pen.y(y + 0.45), this.pen.length(2.5), this.pen.length(1.1),
                corner, corner);
        final var knob = this.pen.color(BoardColor.LEAD);
        final var knobX = x + (this.signals.isHigh(component, "Y") ? 1.6 : 0.3);
        final var knobTop = this.pen.y(y + 0.5);
        this.g.setFill(BoardPen.gradient(0, knobTop, 0, knobTop + this.pen.length(1),
                new Stop(0, knob.interpolate(Color.WHITE, 0.5)), new Stop(1, knob.darker())));
        this.g.fillRoundRect(this.pen.x(knobX), knobTop, this.pen.length(1.1), this.pen.length(1), corner, corner);
        this.pen.designatorAbove(component, x, y - BoardPen.DESIGNATOR_GAP);
    }

    private void drawButton(final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var pressed = this.signals.isHigh(component, "Y");
        this.pen.lead(x + 3, y + 1, x + 4, y + 1);
        this.pen.metalCan(x + 0.2, y, 2.6, 2, 0.1);
        final var centerX = this.pen.x(x + 1.5);
        final var centerY = this.pen.y(y + 1);
        final var radius = this.pen.length(pressed ? 0.68 : 0.75);
        final var cap = this.pen.color(BoardColor.CHIP);
        this.g.setFill(BoardPen.radialGradient(centerX - radius * 0.25, centerY - radius * 0.3, radius * 1.4,
                new Stop(0, cap.interpolate(Color.WHITE, pressed ? 0.15 : 0.25)), new Stop(1, cap)));
        this.pen.fillCircle(centerX, centerY, radius);
        this.g.setStroke(Color.BLACK);
        this.g.setLineWidth(0.8);
        this.pen.strokeCircle(centerX, centerY, radius);
        this.pen.designatorAbove(component, x, y - BoardPen.DESIGNATOR_GAP);
    }

    private void drawClock(final Component component) {
        final var x = component.x();
        final var y = component.y();
        this.pen.lead(x + 4, y + 2, x + 5, y + 2);
        this.pen.metalCan(x, y, 4, 4, 0.3);
        this.g.setStroke(this.pen.color(BoardColor.CHIP));
        this.g.setLineWidth(Math.max(1, this.pen.length(0.1)));
        this.g.beginPath();
        this.g.moveTo(this.pen.x(x + 0.6), this.pen.y(y + 1.8));
        for (final var step : SQUARE_WAVE) {
            this.g.lineTo(this.pen.x(x + step[0]), this.pen.y(y + step[1]));
        }
        this.g.stroke();
        this.pen.text(component.property("frequency").orElse("1") + " Hz", x + 2, y + 3, 0.65, BoardColor.CHIP,
                TextAlignment.CENTER, BoardFont.SEMI_BOLD);
        this.pen.designatorAbove(component, x, y - BoardPen.DESIGNATOR_GAP);
    }

    private void drawConstant(final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var one = "1".equals(component.property("value").orElse("0").strip());
        this.pen.silkscreen(one ? "+5V" : "GND", x + 1.2, y + 1, 0.8, TextAlignment.CENTER);
        this.pen.lead(x + 2.4, y + 1, x + 3, y + 1);
    }

    private void drawInputPin(final Component component) {
        final var x = component.x();
        final var y = component.y();
        this.pen.lead(x + 3, y + 1, x + 4, y + 1);
        drawHeaderPin(x + 3, y + 1);
        this.pen.silkscreen(nameOf(component), x + 1.9, y + 1, 0.8, TextAlignment.RIGHT);
    }

    private void drawOutputPin(final Component component) {
        final var x = component.x();
        final var y = component.y();
        this.pen.lead(x, y + 1, x + 1, y + 1);
        drawHeaderPin(x + 1, y + 1);
        this.pen.silkscreen(nameOf(component), x + 2.1, y + 1, 0.8, TextAlignment.LEFT);
    }

    private static String nameOf(final Component component) {
        return component.property("name").orElse(component.id());
    }

    /// Draws a pin of a pin header: gold in a plastic frame.
    private void drawHeaderPin(final int x, final int y) {
        final var centerX = this.pen.x(x);
        final var centerY = this.pen.y(y);
        final var size = this.pen.length(0.9);
        this.g.setFill(this.pen.color(BoardColor.CHIP));
        this.g.fillRect(centerX - size * 0.7, centerY - size * 0.7, size * 1.4, size * 1.4);
        final var gold = this.pen.color(BoardColor.GOLD);
        final var left = centerX - size / 3;
        final var top = centerY - size / 3;
        this.g.setFill(BoardPen.gradient(left, top, left + size / 1.5, centerY + size / 3,
                new Stop(0, gold.interpolate(Color.WHITE, 0.5)), new Stop(0.5, gold), new Stop(1, gold.darker())));
        this.g.fillRect(left, top, size / 1.5, size / 1.5);
    }

    /// Draws a test point: a gold loop to hook a probe to, with the name of its row in the analyzer beside it.
    private void drawProbe(final Component component) {
        final var x = component.x();
        final var y = component.y();
        this.pen.lead(x, y + 1, x + 1.2, y + 1);
        final var radius = this.pen.length(0.7);
        final var centerX = this.pen.x(x + 1.9);
        final var centerY = this.pen.y(y + 1);
        final var gold = this.pen.color(BoardColor.GOLD);
        this.g.setStroke(gold.darker());
        this.g.setLineWidth(Math.max(1, this.pen.length(0.32)));
        this.pen.strokeCircle(centerX, centerY, radius);
        this.g.setStroke(gold.interpolate(Color.WHITE, 0.4));
        this.g.setLineWidth(Math.max(1, this.pen.length(0.14)));
        this.g.strokeArc(centerX - radius, centerY - radius, 2 * radius, 2 * radius, 60, 120, ArcType.OPEN);
        if (!this.pen.isGlyph()) {
            this.pen.silkscreen(nameOf(component), x + 3.3, y + 1, BoardPen.DESIGNATOR_SIZE, TextAlignment.LEFT);
        }
    }

    /// Draws a text between four corner marks.
    private void drawNote(final Component component, final Footprint footprint) {
        final var x = component.x();
        final var y = component.y();
        this.pen.text(component.property("text").orElse(""), x + 0.5, y + 1, 0.8, BoardColor.SILKSCREEN,
                TextAlignment.LEFT, BoardFont.MEDIUM);
        this.g.setStroke(this.pen.color(BoardColor.SILKSCREEN));
        this.g.setLineWidth(1);
        final var length = 0.4;
        final var right = x + footprint.width();
        final var bottom = y + footprint.height();
        drawCornerMark(x, y, length, length);
        drawCornerMark(right, y, -length, length);
        drawCornerMark(x, bottom, length, -length);
        drawCornerMark(right, bottom, -length, -length);
    }

    private void drawCornerMark(final int x, final int y, final double dx, final double dy) {
        this.g.strokeLine(this.pen.x(x), this.pen.y(y), this.pen.x(x + dx), this.pen.y(y));
        this.g.strokeLine(this.pen.x(x), this.pen.y(y), this.pen.x(x), this.pen.y(y + dy));
    }

    /// Draws a tinned pad, or a round solder joint with a small shadow at the end of a through-hole lead. An open input
    /// is circled.
    private void drawPad(final Component component, final Footprint.Pad pad, final boolean joint) {
        final var x = this.pen.x(component.x() + pad.x());
        final var y = this.pen.y(component.y() + pad.y());
        final var size = this.pen.length(0.42);
        final var tin = this.pen.color(BoardColor.LEAD);
        final var shine = BoardPen.radialGradient(x - size * 0.15, y - size * 0.2, size * 0.7,
                new Stop(0, Color.WHITE), new Stop(0.45, tin), new Stop(1, tin.darker()));
        if (joint) {
            final var radius = this.pen.length(0.27);
            this.g.setFill(BoardColor.black(0.35));
            this.g.fillOval(x - radius + this.pen.length(0.06), y - radius + this.pen.length(0.1), 2 * radius,
                    2 * radius);
            this.g.setFill(shine);
            this.pen.fillCircle(x, y, radius);
            this.g.setStroke(tin.darker().darker());
            this.g.setLineWidth(0.6);
            this.pen.strokeCircle(x, y, radius);
        } else {
            this.g.setFill(shine);
            this.g.fillRoundRect(x - size / 2, y - size / 2, size, size, size / 3, size / 3);
            this.g.setStroke(tin.darker().darker());
            this.g.setLineWidth(0.6);
            this.g.strokeRoundRect(x - size / 2, y - size / 2, size, size, size / 3, size / 3);
        }
        if (!this.pen.isGlyph() && !pad.output() && this.signals.isOpenInput(component, pad.pin())) {
            this.g.setStroke(this.pen.color(BoardColor.UNKNOWN));
            this.g.setLineWidth(Math.max(1.5, this.pen.length(0.08)));
            this.pen.strokeCircle(x, y, size);
        }
    }

    private void drawSelection(final double x, final double y, final double width, final double height) {
        final var left = this.pen.x(x - SELECTION_MARGIN);
        final var top = this.pen.y(y - SELECTION_MARGIN);
        final var w = this.pen.length(width + 2 * SELECTION_MARGIN);
        final var h = this.pen.length(height + 2 * SELECTION_MARGIN);
        this.g.setStroke(this.pen.color(BoardColor.SELECTION));
        this.g.setLineWidth(1.5);
        this.g.setLineDashes(5, 4);
        this.g.strokeRect(left, top, w, h);
        this.g.setLineDashes();
        this.g.setFill(this.pen.color(BoardColor.SELECTION));
        for (final var handleX : new double[] {left, left + w}) {
            for (final var handleY : new double[] {top, top + h}) {
                this.g.fillRect(handleX - SELECTION_HANDLE / 2, handleY - SELECTION_HANDLE / 2, SELECTION_HANDLE,
                        SELECTION_HANDLE);
            }
        }
    }
}
