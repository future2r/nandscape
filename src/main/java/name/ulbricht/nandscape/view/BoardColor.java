package name.ulbricht.nandscape.view;

import javafx.scene.paint.Color;

/// The colors of the board, each set by a CSS property of [BoardView].
enum BoardColor {

    WORKBENCH("-workbench-color", Color.DIMGRAY),
    BOARD("-board-color", Color.GREEN),
    SILKSCREEN("-silkscreen-color", Color.WHITE),
    LOW("-low-color", Color.GREEN),
    HIGH("-high-color", Color.GOLD),
    UNKNOWN("-unknown-color", Color.RED),
    CHIP("-chip-color", Color.BLACK),
    MARKING("-marking-color", Color.GRAY),
    MARKING_SMALL("-marking-small-color", Color.LIGHTGRAY),
    LEAD("-lead-color", Color.SILVER),
    GLASS_BOX_BOARD("-glass-box-board-color", Color.DARKGREEN),
    GOLD("-gold-color", Color.GOLD),
    SELECTION("-selection-color", Color.CYAN),
    RED("-red-color", Color.RED),
    GREEN("-green-color", Color.LIME),
    YELLOW("-yellow-color", Color.YELLOW);

    private final String property;
    private final Color initialValue;

    BoardColor(final String property, final Color initialValue) {
        this.property = property;
        this.initialValue = initialValue;
    }

    /// Returns the name of the CSS property.
    String property() {
        return this.property;
    }

    /// Returns the color without a style sheet.
    Color initialValue() {
        return this.initialValue;
    }

    /// Returns black with an opacity, for shadows.
    static Color black(final double opacity) {
        return translucent(Color.BLACK, opacity);
    }

    /// Returns white with an opacity, for highlights.
    static Color white(final double opacity) {
        return translucent(Color.WHITE, opacity);
    }

    static Color translucent(final Color color, final double opacity) {
        return color.deriveColor(0, 1, 1, opacity);
    }

    /// Returns the color of a light that is off: the same hue with a part of the brightness.
    static Color dimmed(final Color color, final double brightness) {
        return color.deriveColor(0, 1, brightness, 1);
    }
}
