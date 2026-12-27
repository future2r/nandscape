package name.ulbricht.nandscape.view;

import java.util.List;
import java.util.Locale;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.Stop;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.model.Point;

/// Draws the board with the displayed circuit on the workbench.
final class BoardPainter {

    private static final double BOARD_RADIUS = 1;
    /// How far the mounting holes lie from both edges of the board, in grid units.
    private static final double HOLE_INSET = 1.5;
    /// The smallest scale at which the grid is drawn, in pixels per grid unit.
    private static final double MIN_GRID_SCALE = 6;

    private final BoardPen pen;
    private final GraphicsContext g;
    private final BoardViewModel viewModel;
    private final Signals signals;
    private final double width;
    private final double height;

    /// Prepares to draw the board.
    ///
    /// @param pen       the pen, which covers the whole canvas
    /// @param viewModel the state of the board
    /// @param signals   what the displayed circuit shows
    BoardPainter(final BoardPen pen, final BoardViewModel viewModel, final Signals signals) {
        this.pen = pen;
        this.g = pen.graphics();
        this.viewModel = viewModel;
        this.signals = signals;
        this.width = this.g.getCanvas().getWidth();
        this.height = this.g.getCanvas().getHeight();
    }

    /// Draws the piece of board behind a component in the palette.
    void drawGlyphBackground() {
        this.g.clearRect(0, 0, this.width, this.height);
        this.g.setFill(this.pen.color(BoardColor.BOARD));
        this.g.fillRoundRect(0, 0, this.width, this.height, 6, 6);
    }

    /// Draws the workbench: a grey ESD mat with a fine grain.
    void drawWorkbench() {
        this.g.setFill(this.pen.color(BoardColor.WORKBENCH));
        this.g.fillRect(0, 0, this.width, this.height);
        this.g.setFill(BoardTextures.MAT);
        this.g.fillRect(0, 0, this.width, this.height);
    }

    /// Draws the empty board: its shadow, the solder mask, the outline, a mounting hole in every corner and the name
    /// of the circuit as its title.
    void drawBoard(final Area bounds, final String title) {
        final var left = this.pen.x(bounds.left());
        final var top = this.pen.y(bounds.top());
        final var w = this.pen.length(bounds.width());
        final var h = this.pen.length(bounds.height());
        final var radius = this.pen.length(BOARD_RADIUS);
        this.g.setFill(BoardColor.black(0.18));
        this.g.fillRoundRect(left + this.pen.length(0.35), top + this.pen.length(0.6), w, h, 2.6 * radius,
                2.6 * radius);
        this.g.setFill(BoardColor.black(0.3));
        this.g.fillRoundRect(left + this.pen.length(0.15), top + this.pen.length(0.25), w, h, 2 * radius, 2 * radius);
        drawSolderMask(bounds);
        this.g.setStroke(BoardColor.black(0.5));
        this.g.setLineWidth(1);
        this.g.strokeRoundRect(left, top, w, h, 2 * radius, 2 * radius);
        for (final var x : new double[] {bounds.left() + HOLE_INSET, bounds.right() - HOLE_INSET}) {
            for (final var y : new double[] {bounds.top() + HOLE_INSET, bounds.bottom() - HOLE_INSET}) {
                drawMountingHole(this.pen.x(x), this.pen.y(y));
            }
        }
        this.pen.silkscreen(title.toUpperCase(Locale.ROOT), bounds.left() + 2 * HOLE_INSET,
                bounds.bottom() - HOLE_INSET, 0.8, TextAlignment.LEFT);
    }

    /// Draws the solder mask with the grid, the glass weave under it, light falling from the upper left and darker
    /// edges.
    private void drawSolderMask(final Area bounds) {
        final var left = this.pen.x(bounds.left());
        final var top = this.pen.y(bounds.top());
        final var w = this.pen.length(bounds.width());
        final var h = this.pen.length(bounds.height());
        this.g.save();
        roundRectPath(left, top, w, h, this.pen.length(BOARD_RADIUS));
        this.g.clip();
        this.g.setFill(this.pen.color(BoardColor.BOARD));
        this.g.fillRect(left, top, w, h);
        drawGrid(bounds);
        this.g.setFill(BoardTextures.SOLDER_MASK);
        this.g.fillRect(left, top, w, h);
        this.g.setFill(BoardPen.gradient(left, top, left + w, top + h, new Stop(0, BoardColor.white(0.09)),
                new Stop(0.45, Color.TRANSPARENT), new Stop(1, BoardColor.black(0.18))));
        this.g.fillRect(left, top, w, h);
        this.g.setFill(BoardPen.radialGradient(left + w / 2, top + h * 0.45, Math.max(w, h) * 0.75,
                new Stop(0.6, Color.TRANSPARENT), new Stop(1, BoardColor.black(0.28))));
        this.g.fillRect(left, top, w, h);
        this.g.restore();
    }

    private void roundRectPath(final double x, final double y, final double w, final double h, final double radius) {
        this.g.beginPath();
        this.g.moveTo(x + radius, y);
        this.g.arcTo(x + w, y, x + w, y + h, radius);
        this.g.arcTo(x + w, y + h, x, y + h, radius);
        this.g.arcTo(x, y + h, x, y, radius);
        this.g.arcTo(x, y, x + w, y, radius);
        this.g.closePath();
    }

    private void drawGrid(final Area bounds) {
        final var projection = this.pen.projection();
        if (projection.scale() < MIN_GRID_SCALE) {
            return;
        }
        this.g.setFill(BoardColor.translucent(this.pen.color(BoardColor.SILKSCREEN), 0.12));
        final var size = Math.max(1, projection.scale() / 12);
        // only what is visible
        final var right = Math.min(bounds.right(), projection.column(this.width));
        final var bottom = Math.min(bounds.bottom(), projection.row(this.height));
        for (var x = Math.ceil(Math.max(bounds.left(), projection.column(0))); x <= right; x++) {
            for (var y = Math.ceil(Math.max(bounds.top(), projection.row(0))); y <= bottom; y++) {
                this.g.fillRect(this.pen.x(x) - size / 2, this.pen.y(y) - size / 2, size, size);
            }
        }
    }

    /// Draws a plated mounting hole: a tinned ring with the workbench showing through; its center is given in pixels.
    private void drawMountingHole(final double centerX, final double centerY) {
        final var radius = this.pen.length(0.7);
        final var tin = this.pen.color(BoardColor.LEAD);
        this.g.setFill(BoardPen.radialGradient(centerX - radius * 0.3, centerY - radius * 0.35, radius * 1.4,
                new Stop(0, Color.WHITE), new Stop(0.5, tin), new Stop(1, tin.darker())));
        this.pen.fillCircle(centerX, centerY, radius);
        this.g.setFill(this.pen.color(BoardColor.WORKBENCH).darker());
        this.pen.fillCircle(centerX, centerY, this.pen.length(0.4));
    }

    /// Draws the displayed circuit.
    ///
    /// @param layout where its parts are
    /// @param routes the paths of its wires on the board
    void drawCircuit(final BoardLayout layout, final List<List<Point>> routes) {
        final var circuit = layout.editor().circuit();
        final var traces = new TracePainter(this.pen, this.signals);
        for (var index = 0; index < routes.size(); index++) {
            traces.drawWire(circuit.wires().get(index), routes.get(index));
        }
        for (final var junction : circuit.junctions()) {
            traces.drawVia(junction, layout.toBoard(junction.position()));
        }
        final var components = new ComponentPainter(this.pen, this.signals);
        for (final var component : circuit.components()) {
            if (!layout.isOpen(component)) {
                final var at = layout.toBoard(component.position());
                components.draw(layout.editor(),
                        component.movedBy(at.x() - component.x(), at.y() - component.y()));
            }
        }
        for (final var box : layout.glassBoxes()) {
            new GlassBoxPainter(this.pen, this.signals, box, layout.toBoard(box.chip().position())).draw();
        }
    }

    /// Draws what follows the mouse: the pad or junction under it, the wire being drawn and the rubber band.
    void drawInteraction(final BoardLayout layout) {
        this.viewModel.hoveredEndpoint().flatMap(layout.editor()::position).map(layout::toBoard).ifPresent(at -> {
            this.g.setStroke(this.pen.color(BoardColor.SELECTION));
            this.g.setLineWidth(2);
            this.pen.strokeCircle(this.pen.x(at.x()), this.pen.y(at.y()), this.pen.length(0.4));
        });
        new TracePainter(this.pen, this.signals).drawPreview(layout.toBoard(this.viewModel.wirePreview()));
        this.viewModel.rubberBand().ifPresent(corners -> drawRubberBand(
                Area.EMPTY.with(layout.toBoardX(corners[0]), layout.toBoardY(corners[1]))
                        .with(layout.toBoardX(corners[2]), layout.toBoardY(corners[3]))));
    }

    private void drawRubberBand(final Area area) {
        final var left = this.pen.x(area.left());
        final var top = this.pen.y(area.top());
        final var w = this.pen.length(area.width());
        final var h = this.pen.length(area.height());
        this.g.setFill(BoardColor.translucent(this.pen.color(BoardColor.SELECTION), 0.12));
        this.g.fillRect(left, top, w, h);
        this.g.setStroke(this.pen.color(BoardColor.SELECTION));
        this.g.setLineWidth(1);
        this.g.setLineDashes(4, 3);
        this.g.strokeRect(left, top, w, h);
        this.g.setLineDashes();
    }
}
