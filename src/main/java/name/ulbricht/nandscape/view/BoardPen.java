package name.ulbricht.nandscape.view;

import java.util.Locale;
import java.util.function.Function;

import javafx.geometry.VPos;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Component;

/// Draws what the parts on the board are made of: leads, bodies and lettering. Places and sizes are in grid units,
/// unless they are said to be pixels.
final class BoardPen {

    /// The distance of a designator from the body below it.
    static final double DESIGNATOR_GAP = 0.15;
    /// The size of a designator beside a part.
    static final double DESIGNATOR_SIZE = 0.75;
    private static final double LEAD_WIDTH = 0.3;
    private static final double BODY_RADIUS = 0.3;
    /// The smallest lettering on a picture in the palette, in pixels.
    private static final double MIN_GLYPH_FONT = 8;
    /// Below this font height in pixels, lettering on a body is drawn light and bolder instead of etched.
    private static final double MIN_ETCHED_FONT = 7;
    /// How far the dark copy of etched lettering lies up and to the left.
    private static final double ETCH_OFFSET = 0.05;

    private final GraphicsContext g;
    private final Projection projection;
    private final Function<BoardColor, Color> colors;
    private final boolean glyph;

    /// Creates a pen.
    ///
    /// @param g          the canvas
    /// @param projection where the grid lies on the canvas
    /// @param colors     the colors of the style sheet
    /// @param glyph      whether this draws a picture of a single component in the palette rather than the board
    BoardPen(final GraphicsContext g, final Projection projection, final Function<BoardColor, Color> colors,
            final boolean glyph) {
        this.g = g;
        this.projection = projection;
        this.colors = colors;
        this.glyph = glyph;
    }

    /// Returns a pen for a grid that begins at another place of this one.
    BoardPen movedBy(final int columns, final int rows) {
        return new BoardPen(this.g, this.projection.movedBy(columns, rows), this.colors, this.glyph);
    }

    GraphicsContext graphics() {
        return this.g;
    }

    Projection projection() {
        return this.projection;
    }

    boolean isGlyph() {
        return this.glyph;
    }

    Color color(final BoardColor color) {
        return this.colors.apply(color);
    }

    /// Converts a column to a pixel.
    double x(final double column) {
        return this.projection.x(column);
    }

    /// Converts a row to a pixel.
    double y(final double row) {
        return this.projection.y(row);
    }

    /// Converts a length to pixels.
    double length(final double units) {
        return units * this.projection.scale();
    }

    // ---- shapes in pixels ----

    void fillCircle(final double centerX, final double centerY, final double radius) {
        this.g.fillOval(centerX - radius, centerY - radius, 2 * radius, 2 * radius);
    }

    void strokeCircle(final double centerX, final double centerY, final double radius) {
        this.g.strokeOval(centerX - radius, centerY - radius, 2 * radius, 2 * radius);
    }

    /// Returns a gradient from one point to another.
    static LinearGradient gradient(final double startX, final double startY, final double endX, final double endY,
            final Stop... stops) {
        return new LinearGradient(startX, startY, endX, endY, false, CycleMethod.NO_CYCLE, stops);
    }

    /// Returns a gradient from a point outwards.
    static RadialGradient radialGradient(final double centerX, final double centerY, final double radius,
            final Stop... stops) {
        return new RadialGradient(0, 0, centerX, centerY, radius, false, CycleMethod.NO_CYCLE, stops);
    }

    // ---- leads and bodies ----

    /// Draws the leads from all pads of a component to its body, which is one unit away.
    void leads(final Component component, final Footprint footprint) {
        for (final var pad : footprint.pads()) {
            final var x = component.x() + pad.x();
            final var y = component.y() + pad.y();
            lead(x, y, pad.output() ? x - 1 : x + 1, y);
        }
    }

    void lead(final double x1, final double y1, final double x2, final double y2) {
        lead(x1, y1, x2, y2, LEAD_WIDTH);
    }

    /// Draws a horizontal or vertical lead. A tinned lead is round: light along its middle, darker towards its
    /// edges.
    void lead(final double x1, final double y1, final double x2, final double y2, final double width) {
        final var half = length(width / 2);
        final var lead = color(BoardColor.LEAD);
        final var stops = new Stop[] {new Stop(0, lead.brighter()), new Stop(0.45, lead),
            new Stop(1, lead.darker())};
        this.g.setStroke(y1 == y2 ? gradient(0, y(y1) - half, 0, y(y1) + half, stops)
                : gradient(x(x1) - half, 0, x(x1) + half, 0, stops));
        this.g.setLineCap(StrokeLineCap.BUTT);
        this.g.setLineWidth(length(width));
        this.g.strokeLine(x(x1), y(y1), x(x2), y(y2));
    }

    /// Draws the body of a chip.
    void body(final double x, final double y, final double width, final double height) {
        molded(x, y, width, height, BODY_RADIUS, color(BoardColor.CHIP));
    }

    /// Draws a molded or pressed body with a bevel, light falling from the upper left: a soft shadow to the lower
    /// right in two layers, sloped edges (the top one lightest, the bottom one darkest, the left lighter than the
    /// right), the top face and a black outline.
    void molded(final double x, final double y, final double width, final double height, final double radius,
            final Color base) {
        final var left = x(x);
        final var top = y(y);
        final var w = length(width);
        final var h = length(height);
        final var arc = length(2 * radius);
        final var bevel = length(Math.min(0.25, 0.08 * Math.min(width, height)));
        this.g.setFill(BoardColor.black(0.18));
        this.g.fillRoundRect(left + length(0.22), top + length(0.38), w, h, arc * 1.4, arc * 1.4);
        this.g.setFill(BoardColor.black(0.3));
        this.g.fillRoundRect(left + length(0.1), top + length(0.18), w, h, arc, arc);
        final var vertical = bevel / h;
        this.g.setFill(gradient(0, top, 0, top + h,
                new Stop(0, base.interpolate(Color.WHITE, 0.24)),
                new Stop(vertical, base.interpolate(Color.WHITE, 0.1)),
                new Stop(1 - vertical, base.interpolate(Color.BLACK, 0.35)),
                new Stop(1, base.interpolate(Color.BLACK, 0.6))));
        this.g.fillRoundRect(left, top, w, h, arc, arc);
        final var horizontal = bevel / w;
        this.g.setFill(gradient(left, 0, left + w, 0,
                new Stop(0, BoardColor.white(0.07)), new Stop(horizontal, Color.TRANSPARENT),
                new Stop(1 - horizontal, Color.TRANSPARENT), new Stop(1, BoardColor.black(0.3))));
        this.g.fillRoundRect(left, top, w, h, arc, arc);
        final var face = Math.max(0, arc - bevel);
        this.g.setFill(gradient(left, top, left + w, top + h,
                new Stop(0, base.interpolate(Color.WHITE, 0.06)), new Stop(1, base.interpolate(Color.BLACK, 0.18))));
        this.g.fillRoundRect(left + bevel, top + bevel, w - 2 * bevel, h - 2 * bevel, face, face);
        this.g.setStroke(Color.BLACK);
        this.g.setLineWidth(0.8);
        this.g.strokeRoundRect(left, top, w, h, arc, arc);
    }

    /// Draws a metal can: shiny at the top left, darker at the bottom right, with a highlight along its rim.
    void metalCan(final double x, final double y, final double width, final double height, final double radius) {
        final var left = x(x);
        final var top = y(y);
        final var w = length(width);
        final var h = length(height);
        final var arc = length(2 * radius);
        final var metal = color(BoardColor.LEAD);
        this.g.setFill(BoardColor.black(0.35));
        this.g.fillRoundRect(left + length(0.12), top + length(0.2), w, h, arc, arc);
        this.g.setFill(gradient(left, top, left + w, top + h, new Stop(0, metal.interpolate(Color.WHITE, 0.6)),
                new Stop(0.5, metal), new Stop(1, metal.darker())));
        this.g.fillRoundRect(left, top, w, h, arc, arc);
        this.g.setStroke(metal.darker().darker());
        this.g.setLineWidth(0.8);
        this.g.strokeRoundRect(left, top, w, h, arc, arc);
        this.g.setStroke(BoardColor.white(0.55));
        final var inset = length(0.25);
        this.g.strokeRoundRect(left + inset, top + inset, w - 2 * inset, h - 2 * inset, arc * 0.6, arc * 0.6);
    }

    // ---- lettering ----

    /// Prints the designator of a component above its body; a picture in the palette has none.
    ///
    /// @param x the left edge
    /// @param y the lower edge
    void designatorAbove(final Component component, final double x, final double y) {
        if (this.glyph) {
            return;
        }
        this.g.setTextBaseline(VPos.BOTTOM);
        this.g.setTextAlign(TextAlignment.LEFT);
        this.g.setFont(BoardFont.SEMI_BOLD.ofSize(length(DESIGNATOR_SIZE)));
        this.g.setFill(color(BoardColor.SILKSCREEN));
        this.g.fillText(component.id().toUpperCase(Locale.ROOT), x(x), y(y));
    }

    /// Prints the designator of a component at a point; a picture in the palette has none.
    void designatorAt(final Component component, final double x, final double y, final TextAlignment alignment) {
        if (!this.glyph) {
            silkscreen(component.id().toUpperCase(Locale.ROOT), x, y, DESIGNATOR_SIZE, alignment);
        }
    }

    /// Prints bold lettering on the silkscreen, vertically centered at a point.
    void silkscreen(final String text, final double x, final double y, final double size,
            final TextAlignment alignment) {
        text(text, x, y, size, BoardColor.SILKSCREEN, alignment, BoardFont.SEMI_BOLD);
    }

    /// Prints lettering, vertically centered at a point.
    void text(final String text, final double x, final double y, final double size, final BoardColor color,
            final TextAlignment alignment, final BoardFont font) {
        this.g.setTextBaseline(VPos.CENTER);
        this.g.setTextAlign(alignment);
        this.g.setFont(font.ofSize(fontHeight(size)));
        this.g.setFill(color(color));
        this.g.fillText(text, x(x), y(y));
    }

    /// Draws lettering lasered into a body: grey with a dark copy up and to the left, so that it looks engraved; light
    /// and bolder where it is too small for that, at small zoom and in the palette.
    void etched(final String text, final double x, final double y, final double size,
            final TextAlignment alignment) {
        final var height = fontHeight(size);
        if (this.glyph || height < MIN_ETCHED_FONT) {
            text(text, x, y, size, BoardColor.MARKING_SMALL, alignment, BoardFont.SEMI_BOLD);
            return;
        }
        this.g.setTextBaseline(VPos.CENTER);
        this.g.setTextAlign(alignment);
        this.g.setFont(BoardFont.MEDIUM.ofSize(height));
        final var offset = Math.max(0.5, length(ETCH_OFFSET));
        this.g.setFill(BoardColor.black(0.75));
        this.g.fillText(text, x(x) - offset, y(y) - offset);
        this.g.setFill(color(BoardColor.MARKING));
        this.g.fillText(text, x(x), y(y));
    }

    /// Returns the height of lettering in pixels. A picture in the palette is so small that its marking would be
    /// unreadable at scale.
    private double fontHeight(final double size) {
        return this.glyph ? Math.max(MIN_GLYPH_FONT, length(size)) : length(size);
    }
}
