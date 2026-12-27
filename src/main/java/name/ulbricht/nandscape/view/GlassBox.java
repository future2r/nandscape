package name.ulbricht.nandscape.view;

import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Point;

/// An open glass box: an instance drawn as a frame around the circuit inside it. All sizes are in grid units.
///
/// @param chip      the instance
/// @param footprint its footprint while closed
/// @param inside    the editor on its inside
/// @param minX      the leftmost column used inside
/// @param minY      the topmost row used inside
/// @param width     the width of the frame
/// @param height    the height of the frame
record GlassBox(Component chip, Footprint footprint, Editor inside, int minX, int minY, int width, int height) {

    /// The height of the frame above its first row, with the tab that carries the label.
    static final double TAB_HEIGHT = 2.4;
    /// How far the package reaches over the last row.
    static final double OVERHANG = 0.6;
    /// The free space around the inside.
    private static final int MARGIN = 3;

    /// Creates the glass box of an instance, large enough for its inside.
    static GlassBox of(final Component chip, final Footprint footprint, final Editor inside) {
        final var used = usedArea(inside);
        return new GlassBox(chip, footprint, inside, (int) used.left(), (int) used.top(),
                Math.max(footprint.width(), (int) used.width() + 2 * MARGIN),
                Math.max(footprint.height(), (int) used.height() + 2 * MARGIN));
    }

    private static Area usedArea(final Editor inside) {
        var area = Area.EMPTY;
        for (final var component : inside.circuit().components()) {
            final var footprint = inside.footprint(component);
            if (component.isPin()) {
                // only the end of its trace is drawn
                final var pad = footprint.pads().getFirst();
                area = area.with(component.x() + pad.x(), component.y() + pad.y());
            } else {
                area = area.with(component.x(), component.y() - 1, component.x() + footprint.width(),
                        component.y() + footprint.height());
            }
        }
        for (final var junction : inside.circuit().junctions()) {
            area = area.with(junction.x(), junction.y());
        }
        return area.isEmpty() ? new Area(0, 0, 0, 0) : area;
    }

    /// Returns where column 0 and row 0 of the inside are if the frame is at a place.
    Point origin(final Point at) {
        return new Point(at.x() + MARGIN - this.minX, at.y() + MARGIN - this.minY);
    }

    /// Returns the stretch that makes room for the frame when the neighbors move aside.
    Stretch stretch() {
        return new Stretch(this.chip.x() + this.footprint.width(), this.chip.y() + this.footprint.height(),
                this.width - this.footprint.width(), this.height - this.footprint.height());
    }

    /// Moves everything right of `right` by `dx` and everything below `bottom` by `dy`. Every point moves on its
    /// own, so orthogonal traces stay orthogonal.
    record Stretch(int right, int bottom, int dx, int dy) {

        double x(final double x) {
            return x >= this.right ? x + this.dx : x;
        }

        double y(final double y) {
            return y >= this.bottom ? y + this.dy : y;
        }

        /// Undoes the stretch; a point in the gap lands on its edge.
        double inverseX(final double x) {
            return x >= this.right + this.dx ? x - this.dx : Math.min(x, this.right);
        }

        double inverseY(final double y) {
            return y >= this.bottom + this.dy ? y - this.dy : Math.min(y, this.bottom);
        }
    }
}
