package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.PrimitiveType;

/// Draws the components that look like chips: gates, sub-circuits, ROMs and the power-on reset.
final class ChipPainter {

    private static final double PIN_NAME_SIZE = 0.6;
    /// How much of a chip's width the pin names on both sides take.
    private static final double PIN_NAMES_WIDTH = 4.2;

    private final BoardPen pen;
    private final GraphicsContext g;

    ChipPainter(final BoardPen pen) {
        this.pen = pen;
        this.g = pen.graphics();
    }

    void drawGate(final Component component, final Footprint footprint, final PrimitiveType type) {
        final var x = component.x();
        final var y = component.y();
        this.pen.leads(component, footprint);
        this.pen.body(x + 1, y, footprint.width() - 2, footprint.height());
        final var qualifier = switch (type) {
            case NOT -> "1";
            case AND, NAND -> "&";
            case OR, NOR -> "≥1";
            case XOR -> "=1";
            default -> "";
        };
        this.pen.etched(qualifier, x + footprint.width() / 2.0, y + footprint.height() / 2.0, 1.1,
                TextAlignment.CENTER);
        if (type == PrimitiveType.NOT || type == PrimitiveType.NAND || type == PrimitiveType.NOR) {
            drawNegation(x + footprint.width() - 1, y + footprint.pad("Y").orElseThrow().y());
        }
        this.pen.designatorAbove(component, x + 1, y - BoardPen.DESIGNATOR_GAP);
    }

    /// Draws the circle at a negated output.
    private void drawNegation(final int x, final int y) {
        final var radius = this.pen.length(0.28);
        this.g.setStroke(this.pen.color(BoardColor.MARKING));
        this.g.setLineWidth(Math.max(1, this.pen.length(0.08)));
        this.g.strokeOval(this.pen.x(x) - radius * 1.1, this.pen.y(y) - radius, 2 * radius, 2 * radius);
    }

    void drawChip(final Component component, final Footprint footprint, final String name) {
        final var x = component.x();
        final var y = component.y();
        drawShoulderedLeads(component, footprint);
        this.pen.body(x + 1, y, footprint.width() - 2, footprint.height());
        drawRecesses(x, y, footprint);
        if (!this.pen.isGlyph()) {
            // a picture in the palette is too small for the markings
            drawMarkings(x, y, footprint, name);
            this.pen.designatorAbove(component, x + 1, y - BoardPen.DESIGNATOR_GAP);
        }
    }

    /// Draws leads with a wide shoulder at the body, then thin down to the solder joint.
    private void drawShoulderedLeads(final Component component, final Footprint footprint) {
        for (final var pad : footprint.pads()) {
            final var padX = component.x() + pad.x();
            final var padY = component.y() + pad.y();
            final var body = pad.output() ? component.x() + footprint.width() - 1 : component.x() + 1;
            final var inward = pad.output() ? -1 : 1;
            this.pen.lead(body - inward * 0.35, padY, body + inward * 0.05, padY, 0.5);
            this.pen.lead(padX, padY, body - inward * 0.3, padY, 0.2);
        }
    }

    /// Draws the pin names along the edges, and between them the name in capitals, broken into lines and made smaller
    /// if it is too long.
    private void drawMarkings(final int x, final int y, final Footprint footprint, final String name) {
        for (final var pad : footprint.pads()) {
            if (pad.output()) {
                this.pen.etched(pad.pin(), x + (footprint.width() - 1.3), y + pad.y(), PIN_NAME_SIZE,
                        TextAlignment.RIGHT);
            } else {
                this.pen.etched(pad.pin(), x + 1.3, y + pad.y(), PIN_NAME_SIZE, TextAlignment.LEFT);
            }
        }
        final var fitted = FittedName.of(name.toUpperCase(Locale.ROOT), footprint.width() - PIN_NAMES_WIDTH,
                footprint.height() - 1);
        final var top = y + (footprint.height() - fitted.height()) / 2.0;
        for (var index = 0; index < fitted.lines().size(); index++) {
            this.pen.etched(fitted.lines().get(index), x + footprint.width() / 2.0,
                    top + fitted.lineHeight() * (index + 0.5), fitted.size(), TextAlignment.CENTER);
        }
    }

    /// Draws what is pressed into a chip: the notch and the pin-1 dimple, dark at the top with a light lower rim,
    /// and the ejector mark at the bottom.
    private void drawRecesses(final int x, final int y, final Footprint footprint) {
        final var chip = this.pen.color(BoardColor.CHIP);
        final var top = this.pen.y(y);
        final var notchX = this.pen.x(x + footprint.width() / 2.0);
        final var notch = this.pen.length(0.4);
        this.g.setFill(BoardPen.gradient(0, top, 0, top + notch,
                new Stop(0, chip.interpolate(Color.BLACK, 0.75)), new Stop(1, chip.interpolate(Color.WHITE, 0.05))));
        this.g.fillArc(notchX - notch, top - notch, 2 * notch, 2 * notch, 180, 180, ArcType.CHORD);
        this.g.setStroke(chip.interpolate(Color.WHITE, 0.25));
        this.g.setLineWidth(Math.max(0.6, this.pen.length(0.04)));
        this.g.strokeArc(notchX - notch, top - notch, 2 * notch, 2 * notch, 200, 140, ArcType.OPEN);
        final var dimple = this.pen.length(0.14);
        final var dimpleX = this.pen.x(x + 1.5);
        final var dimpleY = this.pen.y(y + 0.5);
        this.g.setFill(BoardPen.radialGradient(dimpleX + dimple * 0.3, dimpleY + dimple * 0.35, dimple * 1.2,
                new Stop(0, chip.interpolate(Color.BLACK, 0.3)), new Stop(0.7, chip.interpolate(Color.BLACK, 0.65)),
                new Stop(1, chip.interpolate(Color.WHITE, 0.2))));
        this.pen.fillCircle(dimpleX, dimpleY, dimple);
        if (footprint.height() >= 4) {
            this.g.setStroke(BoardColor.black(0.4));
            this.pen.strokeCircle(notchX, this.pen.y(y + footprint.height() - 0.6), this.pen.length(0.28));
        }
    }

    /// Draws a small chip marked with RST.
    void drawPowerOnReset(final Component component) {
        final var x = component.x();
        final var y = component.y();
        this.pen.lead(x + 3.2, y + 1, x + 4, y + 1);
        this.pen.body(x + 0.2, y + 0.2, 3, 1.6);
        this.pen.etched("RST", x + 1.7, y + 1, 0.65, TextAlignment.CENTER);
        this.pen.designatorAt(component, x + 1.7, y - 0.5, TextAlignment.CENTER);
    }

    /// A name broken into lines that fit a width.
    ///
    /// @param lines the lines
    /// @param size  the font size in grid units
    private record FittedName(List<String> lines, double size) {

        private static final double MAX_SIZE = 0.7;
        private static final double MIN_SIZE = 0.35;
        private static final double LINE_SPACING = 1.15;
        /// Names are measured at a hundred times their size, as tiny fonts are measured imprecisely.
        private static final double MEASURE_SCALE = 100;

        /// Breaks a name into lines at spaces and after hyphens and makes it smaller until it fits.
        static FittedName of(final String name, final double width, final double height) {
            // a part that ends with a hyphen is joined to the next one without a space
            final var words = name.strip().split("\\s+|(?<=-)");
            final var limit = width * MEASURE_SCALE;
            var size = MAX_SIZE;
            while (true) {
                // measured in the wider of the two weights, so that the lines do not change with the zoom
                final var font = BoardFont.SEMI_BOLD.ofSize(size * MEASURE_SCALE);
                final var lines = new ArrayList<String>();
                var widest = 0.0;
                for (final var word : words) {
                    final var joined = lines.isEmpty() ? word : join(lines.getLast(), word);
                    if (!lines.isEmpty() && BoardFont.widthOf(joined, font) <= limit) {
                        lines.set(lines.size() - 1, joined);
                    } else {
                        lines.add(word);
                    }
                    widest = Math.max(widest, BoardFont.widthOf(lines.getLast(), font));
                }
                final var fitted = new FittedName(lines, size);
                if (size <= MIN_SIZE || widest <= limit && fitted.height() <= height) {
                    return fitted;
                }
                size = Math.max(MIN_SIZE, size * 0.9);
            }
        }

        private static String join(final String line, final String word) {
            return line.endsWith("-") ? line + word : line + " " + word;
        }

        double lineHeight() {
            return this.size * LINE_SPACING;
        }

        double height() {
            return lineHeight() * this.lines.size();
        }
    }
}
