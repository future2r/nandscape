package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Point;

/// Where the parts of the displayed circuit are on the board: like in the circuit, but moved aside where a glass box
/// is open.
final class BoardLayout {

    /// The free space between the circuit and the edge of the board, in grid units.
    private static final double MARGIN = 4;
    private static final double MIN_WIDTH = 40;
    private static final double MIN_HEIGHT = 24;

    private final Editor editor;
    private final List<GlassBox> glassBoxes;
    private final List<GlassBox.Stretch> stretches;

    private BoardLayout(final Editor editor, final List<GlassBox> glassBoxes) {
        this.editor = editor;
        this.glassBoxes = glassBoxes;
        this.stretches = glassBoxes.stream().map(GlassBox::stretch).toList();
    }

    /// Lays out the displayed circuit with its open glass boxes.
    static BoardLayout of(final BoardViewModel viewModel) {
        final var editor = viewModel.displayed();
        final var boxes = new ArrayList<GlassBox>();
        for (final var id : viewModel.openGlassBoxes()) {
            final var chip = editor.circuit().component(id);
            final var inside = viewModel.inside(id);
            if (chip.isPresent() && inside.isPresent()) {
                boxes.add(GlassBox.of(chip.get(), editor.footprint(chip.get()), inside.get()));
            }
        }
        return new BoardLayout(editor, boxes);
    }

    /// Returns the displayed circuit.
    Editor editor() {
        return this.editor;
    }

    List<GlassBox> glassBoxes() {
        return this.glassBoxes;
    }

    /// Tells whether a component is drawn as an open glass box.
    boolean isOpen(final Component component) {
        return this.glassBoxes.stream().anyMatch(box -> box.chip().id().equals(component.id()));
    }

    /// Finds the open glass box at a point of the board.
    Optional<GlassBox> glassBoxAt(final double x, final double y) {
        return this.glassBoxes.stream().filter(box -> {
            final var at = toBoard(box.chip().position());
            return x >= at.x() && x <= at.x() + box.width() && y >= at.y() - GlassBox.TAB_HEIGHT
                    && y <= at.y() + box.height() + GlassBox.OVERHANG;
        }).findFirst();
    }

    /// Returns the paths of the wires on the board, in the order of the wires.
    List<List<Point>> routes() {
        return this.editor.circuit().wires().stream().map(wire -> toBoard(this.editor.route(wire))).toList();
    }

    /// Returns the board: everything that is drawn with a margin around it, at least a minimum size; an empty
    /// circuit gets the board from the origin.
    ///
    /// @param routes the paths of the wires, from [#routes()]
    Area bounds(final List<List<Point>> routes) {
        final var used = usedArea(routes);
        if (used.isEmpty()) {
            return new Area(0, 0, MIN_WIDTH, MIN_HEIGHT);
        }
        var left = Math.floor(used.left() - MARGIN);
        var top = Math.floor(used.top() - MARGIN);
        var right = Math.ceil(used.right() + MARGIN);
        var bottom = Math.ceil(used.bottom() + MARGIN);
        if (right - left < MIN_WIDTH) {
            left = Math.floor((left + right - MIN_WIDTH) / 2);
            right = left + MIN_WIDTH;
        }
        if (bottom - top < MIN_HEIGHT) {
            top = Math.floor((top + bottom - MIN_HEIGHT) / 2);
            bottom = top + MIN_HEIGHT;
        }
        return new Area(left, top, right, bottom);
    }

    private Area usedArea(final List<List<Point>> routes) {
        var area = Area.EMPTY;
        for (final var component : this.editor.circuit().components()) {
            final var at = toBoard(component.position());
            final var footprint = this.editor.footprint(component);
            area = area.with(at.x(), at.y() - 1, at.x() + footprint.width(), at.y() + footprint.height());
        }
        for (final var route : routes) {
            for (final var point : route) {
                area = area.with(point.x(), point.y());
            }
        }
        for (final var junction : this.editor.circuit().junctions()) {
            final var at = toBoard(junction.position());
            area = area.with(at.x(), at.y());
        }
        for (final var box : this.glassBoxes) {
            final var at = toBoard(box.chip().position());
            area = area.with(at.x(), at.y() - GlassBox.TAB_HEIGHT, at.x() + box.width(),
                    at.y() + box.height() + GlassBox.OVERHANG);
        }
        return area;
    }

    /// Converts points of the circuit to the board.
    List<Point> toBoard(final List<Point> points) {
        return points.stream().map(this::toBoard).toList();
    }

    /// Converts a point of the circuit to the board.
    Point toBoard(final Point point) {
        return new Point((int) toBoardX(point.x()), (int) toBoardY(point.y()));
    }

    /// Converts a column of the circuit to the board.
    double toBoardX(final double x) {
        var result = x;
        for (final var stretch : this.stretches) {
            result = stretch.x(result);
        }
        return result;
    }

    /// Converts a row of the circuit to the board.
    double toBoardY(final double y) {
        var result = y;
        for (final var stretch : this.stretches) {
            result = stretch.y(result);
        }
        return result;
    }

    /// Converts a column of the board to the circuit, undoing the room made for open glass boxes.
    double toCircuitX(final double x) {
        var result = x;
        for (final var stretch : this.stretches.reversed()) {
            result = stretch.inverseX(result);
        }
        return result;
    }

    /// Converts a row of the board to the circuit, undoing the room made for open glass boxes.
    double toCircuitY(final double y) {
        var result = y;
        for (final var stretch : this.stretches.reversed()) {
            result = stretch.inverseY(result);
        }
        return result;
    }
}
