package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

import javafx.animation.AnimationTimer;
import javafx.css.CssMetaData;
import javafx.css.Styleable;
import javafx.css.StyleableProperty;
import javafx.css.StyleablePropertyFactory;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.ImagePattern;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Logic;

/// The circuit board: draws the circuit of a [BoardViewModel] as a printed circuit board and passes the mouse to
/// it in grid units. Zoom and scroll position belong to the view. All colors come from the style sheet.
public final class BoardView extends Region {

    /// The prefix of the drag-and-drop content that carries a component type from the palette.
    public static final String DRAG_PREFIX = "nandscape:";

    /// Pixels per grid unit at 100 %.
    private static final double GRID = 10;
    private static final double MIN_ZOOM = 0.5;
    private static final double MAX_ZOOM = 6;
    /// The free space around the inside of an open glass box, in grid units.
    private static final int GLASS_BOX_MARGIN = 3;
    private static final double DEFAULT_ZOOM = 2;
    private static final double ZOOM_STEP = 1.1;
    /// The margin around the circuit when it is fitted into the window, in grid units.
    private static final double FIT_MARGIN = 3;
    private static final double GLYPH_MARGIN = 0.5;
    private static final String GLYPH = "#glyph";
    private static final double MIN_GLYPH_FONT = 8;
    /// The size of the tile of the board texture, in pixels.
    private static final int TEXTURE_SIZE = 160;
    /// How wide a thread of the glass weave is, in pixels.
    private static final int THREAD_WIDTH = 4;
    private static final Image MASK_TEXTURE = maskTexture();
    private static final double CHIP_NAME_SIZE = 0.7;
    private static final double MIN_CHIP_NAME_SIZE = 0.35;
    /// How much of a chip's width the pin names on both sides take.
    private static final double CHIP_NAME_MARGIN = 4.2;
    private static final double LINE_SPACING = 1.15;
    private static final double MEASURE_SCALE = 100;
    /// How often an oscillating net blinks, in nanoseconds per half period.
    private static final long BLINK = 250_000_000L;
    /// The square wave on the clock, as points relative to its corner.
    private static final double[][] SQUARE_WAVE =
        {{1.2, 1.8}, {1.2, 1.0}, {2.0, 1.0}, {2.0, 1.8}, {2.8, 1.8}, {2.8, 1.0}, {3.4, 1.0}};

    private static final StyleablePropertyFactory<BoardView> STYLES =
            new StyleablePropertyFactory<>(Region.getClassCssMetaData());

    private final StyleableProperty<Paint> boardColor =
            STYLES.createStyleablePaintProperty(this, "boardColor", "-board-color", v -> v.boardColor, Color.GREEN);
    private final StyleableProperty<Paint> silkscreenColor = STYLES.createStyleablePaintProperty(this,
            "silkscreenColor", "-silkscreen-color", v -> v.silkscreenColor, Color.WHITE);
    private final StyleableProperty<Paint> lowColor =
            STYLES.createStyleablePaintProperty(this, "lowColor", "-low-color", v -> v.lowColor, Color.GREEN);
    private final StyleableProperty<Paint> highColor =
            STYLES.createStyleablePaintProperty(this, "highColor", "-high-color", v -> v.highColor, Color.GOLD);
    private final StyleableProperty<Paint> unknownColor = STYLES.createStyleablePaintProperty(this,
            "unknownColor", "-unknown-color", v -> v.unknownColor, Color.RED);
    private final StyleableProperty<Paint> chipColor =
            STYLES.createStyleablePaintProperty(this, "chipColor", "-chip-color", v -> v.chipColor, Color.BLACK);
    private final StyleableProperty<Paint> markingColor = STYLES.createStyleablePaintProperty(this,
            "markingColor", "-marking-color", v -> v.markingColor, Color.GRAY);
    private final StyleableProperty<Paint> leadColor =
            STYLES.createStyleablePaintProperty(this, "leadColor", "-lead-color", v -> v.leadColor, Color.SILVER);
    private final StyleableProperty<Paint> glassBoxBoardColor = STYLES.createStyleablePaintProperty(this,
            "glassBoxBoardColor", "-glass-box-board-color", v -> v.glassBoxBoardColor, Color.DARKGREEN);
    private final StyleableProperty<Paint> goldColor =
            STYLES.createStyleablePaintProperty(this, "goldColor", "-gold-color", v -> v.goldColor, Color.GOLD);
    private final StyleableProperty<Paint> selectionColor = STYLES.createStyleablePaintProperty(this,
            "selectionColor", "-selection-color", v -> v.selectionColor, Color.CYAN);
    private final StyleableProperty<Paint> redColor =
            STYLES.createStyleablePaintProperty(this, "redColor", "-red-color", v -> v.redColor, Color.RED);
    private final StyleableProperty<Paint> greenColor =
            STYLES.createStyleablePaintProperty(this, "greenColor", "-green-color", v -> v.greenColor, Color.LIME);
    private final StyleableProperty<Paint> yellowColor = STYLES.createStyleablePaintProperty(this,
            "yellowColor", "-yellow-color", v -> v.yellowColor, Color.YELLOW);

    private final BoardViewModel viewModel;
    private final Canvas canvas = new Canvas();
    /// Whether this is a picture of a single component in the palette rather than the board.
    private final boolean glyph;
    private double zoom = DEFAULT_ZOOM;
    private double offsetX = GRID * DEFAULT_ZOOM;
    private double offsetY = GRID * DEFAULT_ZOOM;
    private boolean spaceDown;
    /// The path of the instance whose inside is being drawn, followed by `/`; empty for the displayed circuit.
    private String prefix = "";
    private boolean panning;
    private double panX;
    private double panY;
    private long now;

    /// Creates the board.
    ///
    /// @param viewModel the state of the board
    public BoardView(final BoardViewModel viewModel) {
        this(viewModel, false);
        setFocusTraversable(true);
        addEventHandler(MouseEvent.MOUSE_PRESSED, this::mousePressed);
        addEventHandler(MouseEvent.MOUSE_DRAGGED, this::mouseDragged);
        addEventHandler(MouseEvent.MOUSE_RELEASED, this::mouseReleased);
        addEventHandler(MouseEvent.MOUSE_MOVED, e -> viewModel.moved(modelX(e.getX()), modelY(e.getY())));
        addEventHandler(ScrollEvent.SCROLL, this::scrolled);
        addEventHandler(KeyEvent.KEY_PRESSED, this::keyPressed);
        addEventHandler(KeyEvent.KEY_RELEASED, e -> {
            if (e.getCode() == KeyCode.SPACE) {
                this.spaceDown = false;
            }
        });
        addEventHandler(DragEvent.DRAG_OVER, e -> {
            if (paletteType(e).isPresent()) {
                e.acceptTransferModes(TransferMode.COPY);
            }
            e.consume();
        });
        addEventHandler(DragEvent.DRAG_DROPPED, e -> {
            final var type = paletteType(e);
            type.ifPresent(t -> viewModel.drop(t, modelX(e.getX()), modelY(e.getY())));
            e.setDropCompleted(type.isPresent());
            e.consume();
        });
        new AnimationTimer() {
            @Override
            public void handle(final long nanoTime) {
                BoardView.this.now = nanoTime;
                viewModel.frame();
            }
        }.start();
    }

    private BoardView(final BoardViewModel viewModel, final boolean glyph) {
        this.viewModel = viewModel;
        this.glyph = glyph;
        getStyleClass().add("board-view");
        getChildren().add(this.canvas);
        viewModel.revisionProperty().subscribe(this::redraw);
    }

    /// Creates the picture of a component for the palette: the component alone on a piece of board, drawn as on the
    /// board but without its designator.
    ///
    /// @param circuits the circuits of the project, which an instance of a sub-circuit needs
    /// @param type the type of the component
    /// @return a picture that takes no input
    public static BoardView glyph(final List<Circuit> circuits, final String type) {
        final var all = new ArrayList<>(circuits);
        all.add(new Circuit(GLYPH, GLYPH, List.of(Component.of("u1", type, 0, 0)), List.of(), List.of()));
        final var viewModel = new BoardViewModel(() -> 0L);
        viewModel.setProject(new Project(GLYPH, all));
        final var view = new BoardView(viewModel, true);
        view.getStyleClass().add("palette-glyph");
        view.setMouseTransparent(true);
        return view;
    }

    /// Returns the CSS properties of the board.
    ///
    /// @return the properties of a region and the colors of the board
    public static List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
        return STYLES.getCssMetaData();
    }

    @Override
    public List<CssMetaData<? extends Styleable, ?>> getCssMetaData() {
        return getClassCssMetaData();
    }

    /// Returns the zoom factor.
    ///
    /// @return 1 for 100 %
    public double getZoom() {
        return this.zoom;
    }

    /// Fits the circuit into the visible area (Ctrl+0).
    public void fit() {
        final var editor = this.viewModel.editor();
        final var circuit = editor.circuit();
        if (circuit.components().isEmpty() && circuit.junctions().isEmpty()) {
            this.zoom = DEFAULT_ZOOM;
            this.offsetX = GRID * this.zoom;
            this.offsetY = GRID * this.zoom;
            redraw();
            return;
        }
        var left = Double.MAX_VALUE;
        var top = Double.MAX_VALUE;
        var right = -Double.MAX_VALUE;
        var bottom = -Double.MAX_VALUE;
        for (final var component : circuit.components()) {
            final var footprint = editor.footprint(component);
            left = Math.min(left, component.x());
            top = Math.min(top, component.y() - (this.glyph ? 0 : 1));
            right = Math.max(right, component.x() + footprint.width());
            bottom = Math.max(bottom, component.y() + footprint.height());
        }
        for (final var wire : circuit.wires()) {
            for (final var point : editor.route(wire)) {
                left = Math.min(left, point.x());
                top = Math.min(top, point.y());
                right = Math.max(right, point.x());
                bottom = Math.max(bottom, point.y());
            }
        }
        for (final var id : this.viewModel.openGlassBoxes()) {
            final var box = glassBox(editor, id);
            if (box.isPresent()) {
                final var chip = box.get().chip();
                top = Math.min(top, chip.y() - 3);
                right = Math.max(right, chip.x() + box.get().width());
                bottom = Math.max(bottom, chip.y() + box.get().height() + 1);
                right += box.get().stretch().dx();
                bottom += box.get().stretch().dy();
            }
        }
        final var margin = this.glyph ? GLYPH_MARGIN : FIT_MARGIN;
        left -= margin;
        top -= margin;
        right += margin;
        bottom += margin;
        final var width = Math.max(1, getWidth());
        final var height = Math.max(1, getHeight());
        final var fitting = Math.min(width / ((right - left) * GRID), height / ((bottom - top) * GRID));
        this.zoom = this.glyph ? fitting : Math.clamp(fitting, MIN_ZOOM, MAX_ZOOM);
        final var scale = GRID * this.zoom;
        this.offsetX = (width - (right + left) * scale) / 2;
        this.offsetY = (height - (bottom + top) * scale) / 2;
        redraw();
    }

    @Override
    protected void layoutChildren() {
        this.canvas.setWidth(getWidth());
        this.canvas.setHeight(getHeight());
        if (this.glyph) {
            fit();
        } else {
            redraw();
        }
    }

    // ---- input ----

    private void mousePressed(final MouseEvent e) {
        requestFocus();
        if (e.getButton() == MouseButton.MIDDLE || e.getButton() == MouseButton.PRIMARY && this.spaceDown) {
            this.panning = true;
            this.panX = e.getX();
            this.panY = e.getY();
        } else if (e.getButton() == MouseButton.PRIMARY) {
            if (glassBoxPressed(gridX(e.getX()), gridY(e.getY()), e.getClickCount())) {
                return;
            }
            if (e.getClickCount() == 2) {
                this.viewModel.doubleClicked(modelX(e.getX()), modelY(e.getY()), e.isShortcutDown());
            } else {
                this.viewModel.pressed(modelX(e.getX()), modelY(e.getY()), e.isShiftDown());
            }
        }
    }

    /// Handles a press on an open glass box: its inside is read-only; a double-click on an instance inside opens it in
    /// a tab, a double-click anywhere else on the frame closes the glass box.
    ///
    /// @return `true` if the press was on a glass box
    private boolean glassBoxPressed(final double x, final double y, final int clicks) {
        final var editor = this.viewModel.displayed();
        final var boxes = openGlassBoxes(editor);
        final var stretches = boxes.stream().map(GlassBox::stretch).toList();
        for (final var box : boxes) {
            final var at = map(new Point(box.chip().x(), box.chip().y()), stretches);
            if (x < at.x() || x > at.x() + box.width() || y < at.y() - 2.4 || y > at.y() + box.height() + 0.6) {
                continue;
            }
            if (clicks == 2) {
                final var inner = box.inside().componentAt(x - (at.x() + GLASS_BOX_MARGIN - box.minX()),
                        y - (at.y() + GLASS_BOX_MARGIN - box.minY()));
                if (inner.flatMap(box.inside()::definition).isPresent()) {
                    this.viewModel.openInside(box.chip().id(), inner.get().id());
                } else {
                    this.viewModel.toggleGlassBox(box.chip().id());
                }
            }
            return true;
        }
        return false;
    }

    /// Converts a mouse column to the circuit, undoing the room made for open glass boxes.
    private double modelX(final double x) {
        final var stretches = openGlassBoxes(this.viewModel.displayed()).stream().map(GlassBox::stretch).toList();
        var result = gridX(x);
        for (final var stretch : stretches.reversed()) {
            result = stretch.inverseX(result);
        }
        return result;
    }

    /// Converts a mouse row to the circuit, undoing the room made for open glass boxes.
    private double modelY(final double y) {
        final var stretches = openGlassBoxes(this.viewModel.displayed()).stream().map(GlassBox::stretch).toList();
        var result = gridY(y);
        for (final var stretch : stretches.reversed()) {
            result = stretch.inverseY(result);
        }
        return result;
    }

    private void mouseDragged(final MouseEvent e) {
        if (this.panning) {
            this.offsetX += e.getX() - this.panX;
            this.offsetY += e.getY() - this.panY;
            this.panX = e.getX();
            this.panY = e.getY();
            redraw();
        } else if (e.isPrimaryButtonDown()) {
            this.viewModel.dragged(modelX(e.getX()), modelY(e.getY()));
        }
    }

    private void mouseReleased(final MouseEvent e) {
        if (this.panning) {
            this.panning = false;
        } else if (e.getButton() == MouseButton.PRIMARY) {
            this.viewModel.released(modelX(e.getX()), modelY(e.getY()));
        }
    }

    private void scrolled(final ScrollEvent e) {
        if (e.isControlDown()) {
            final var factor = e.getDeltaY() > 0 ? ZOOM_STEP : 1 / ZOOM_STEP;
            final var newZoom = Math.clamp(this.zoom * factor, MIN_ZOOM, MAX_ZOOM);
            final var x = gridX(e.getX());
            final var y = gridY(e.getY());
            this.zoom = newZoom;
            this.offsetX = e.getX() - x * GRID * newZoom;
            this.offsetY = e.getY() - y * GRID * newZoom;
        } else if (e.isShiftDown()) {
            this.offsetX += e.getDeltaY() + e.getDeltaX();
        } else {
            this.offsetX += e.getDeltaX();
            this.offsetY += e.getDeltaY();
        }
        redraw();
        e.consume();
    }

    private void keyPressed(final KeyEvent e) {
        if (e.getCode() == KeyCode.ESCAPE) {
            this.viewModel.cancel();
            e.consume();
        } else if (e.getCode() == KeyCode.SPACE) {
            this.spaceDown = true;
            e.consume();
        }
    }

    private static Optional<String> paletteType(final DragEvent e) {
        final var content = e.getDragboard().hasString() ? e.getDragboard().getString() : "";
        return content.startsWith(DRAG_PREFIX) ? Optional.of(content.substring(DRAG_PREFIX.length()))
                : Optional.empty();
    }

    private double scale() {
        return GRID * this.zoom;
    }

    private double gridX(final double x) {
        return (x - this.offsetX) / scale();
    }

    private double gridY(final double y) {
        return (y - this.offsetY) / scale();
    }

    private double px(final double x) {
        return this.offsetX + x * scale();
    }

    private double py(final double y) {
        return this.offsetY + y * scale();
    }

    // ---- drawing ----

    private void redraw() {
        final var g = this.canvas.getGraphicsContext2D();
        final var width = this.canvas.getWidth();
        final var height = this.canvas.getHeight();
        if (this.glyph) {
            g.clearRect(0, 0, width, height);
            g.setFill(this.boardColor.getValue());
            g.fillRoundRect(0, 0, width, height, 6, 6);
        } else {
            g.setFill(this.boardColor.getValue());
            g.fillRect(0, 0, width, height);
            drawGrid(g, width, height);
            // the glass weave under the mask, light falling from the upper left, darker edges
            g.setFill(new ImagePattern(MASK_TEXTURE, 0, 0, TEXTURE_SIZE, TEXTURE_SIZE, false));
            g.fillRect(0, 0, width, height);
            g.setFill(new LinearGradient(0, 0, width, height, false, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.WHITE.deriveColor(0, 1, 1, 0.09)), new Stop(0.45, Color.TRANSPARENT),
                    new Stop(1, Color.BLACK.deriveColor(0, 1, 1, 0.18))));
            g.fillRect(0, 0, width, height);
            g.setFill(new RadialGradient(0, 0, width / 2, height * 0.45, Math.max(width, height) * 0.75, false,
                    CycleMethod.NO_CYCLE, new Stop(0.6, Color.TRANSPARENT),
                    new Stop(1, Color.BLACK.deriveColor(0, 1, 1, 0.28))));
            g.fillRect(0, 0, width, height);
        }

        final var editor = this.viewModel.displayed();
        final var circuit = editor.circuit();
        final var boxes = openGlassBoxes(editor);
        final var stretches = boxes.stream().map(GlassBox::stretch).toList();
        for (final var wire : circuit.wires()) {
            drawWire(g, wire, editor.route(wire).stream().map(p -> map(p, stretches)).toList());
        }
        for (final var junction : circuit.junctions()) {
            final var at = map(new Point(junction.x(), junction.y()), stretches);
            drawVia(g, new Junction(junction.id(), at.x(), at.y()));
        }
        for (final var component : circuit.components()) {
            if (boxes.stream().noneMatch(box -> box.chip().id().equals(component.id()))) {
                final var at = map(new Point(component.x(), component.y()), stretches);
                drawComponent(g, editor, new Component(component.id(), component.type(), at.x(), at.y(),
                        component.properties()));
            }
        }
        for (final var box : boxes) {
            drawGlassBox(g, box, map(new Point(box.chip().x(), box.chip().y()), stretches));
        }
        final var hovered = this.viewModel.hoveredEndpoint();
        hovered.flatMap(editor::position).map(p -> map(p, stretches)).ifPresent(point -> {
            g.setStroke(this.selectionColor.getValue());
            g.setLineWidth(2);
            final var r = 0.4 * scale();
            g.strokeOval(px(point.x()) - r, py(point.y()) - r, 2 * r, 2 * r);
        });
        drawPreview(g, stretches);
    }

    // ---- glass box ----

    /// An open glass box: the instance, the editor on its inside, the bounds of the inside and the size of the
    /// frame, all in grid units.
    private record GlassBox(Component chip, Footprint footprint, Editor inside, int minX, int minY, int width,
            int height) {

        /// The stretch that makes room for the frame when the neighbors move aside.
        Stretch stretch() {
            return new Stretch(this.chip.x() + this.footprint.width(), this.chip.y() + this.footprint.height(),
                    this.width - this.footprint.width(), this.height - this.footprint.height());
        }
    }

    /// Moves everything right of `right` by `dx` and everything below `bottom` by `dy`. Every point moves on its
    /// own, so orthogonal traces stay orthogonal.
    private record Stretch(int right, int bottom, int dx, int dy) {

        Point apply(final Point point) {
            return new Point((int) x(point.x()), (int) y(point.y()));
        }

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

    private static Point map(final Point point, final List<Stretch> stretches) {
        var result = point;
        for (final var stretch : stretches) {
            result = stretch.apply(result);
        }
        return result;
    }

    private static double mapX(final double x, final List<Stretch> stretches) {
        var result = x;
        for (final var stretch : stretches) {
            result = stretch.x(result);
        }
        return result;
    }

    private static double mapY(final double y, final List<Stretch> stretches) {
        var result = y;
        for (final var stretch : stretches) {
            result = stretch.y(result);
        }
        return result;
    }

    private List<GlassBox> openGlassBoxes(final Editor editor) {
        final var boxes = new ArrayList<GlassBox>();
        for (final var id : this.viewModel.openGlassBoxes()) {
            glassBox(editor, id).ifPresent(boxes::add);
        }
        return boxes;
    }

    private Optional<GlassBox> glassBox(final Editor editor, final String id) {
        final var chip = editor.circuit().component(id);
        final var inside = this.viewModel.inside(id);
        if (chip.isEmpty() || inside.isEmpty()) {
            return Optional.empty();
        }
        var minX = Integer.MAX_VALUE;
        var minY = Integer.MAX_VALUE;
        var maxX = Integer.MIN_VALUE;
        var maxY = Integer.MIN_VALUE;
        final var circuit = inside.get().circuit();
        for (final var component : circuit.components()) {
            if (isPin(component)) {
                final var pad = inside.get().footprint(component).pads().getFirst();
                minX = Math.min(minX, component.x() + pad.x());
                minY = Math.min(minY, component.y() + pad.y());
                maxX = Math.max(maxX, component.x() + pad.x());
                maxY = Math.max(maxY, component.y() + pad.y());
                continue;
            }
            final var footprint = inside.get().footprint(component);
            minX = Math.min(minX, component.x());
            minY = Math.min(minY, component.y() - 1);
            maxX = Math.max(maxX, component.x() + footprint.width());
            maxY = Math.max(maxY, component.y() + footprint.height());
        }
        for (final var junction : circuit.junctions()) {
            minX = Math.min(minX, junction.x());
            minY = Math.min(minY, junction.y());
            maxX = Math.max(maxX, junction.x());
            maxY = Math.max(maxY, junction.y());
        }
        if (minX > maxX) {
            minX = 0;
            minY = 0;
            maxX = 0;
            maxY = 0;
        }
        final var footprint = editor.footprint(chip.get());
        return Optional.of(new GlassBox(chip.get(), footprint, inside.get(), minX, minY,
                Math.max(footprint.width(), maxX - minX + 2 * GLASS_BOX_MARGIN),
                Math.max(footprint.height(), maxY - minY + 2 * GLASS_BOX_MARGIN)));
    }

    private static boolean isPin(final Component component) {
        return component.primitive().filter(t -> t == PrimitiveType.INPUT_PIN || t == PrimitiveType.OUTPUT_PIN)
                .isPresent();
    }

    /// Draws an open glass box like an EPROM with a quartz window: package, gold window rim, the inside on a darker
    /// board, the pins as gold bond pads on the frame where the outer traces end.
    private void drawGlassBox(final GraphicsContext g, final GlassBox box, final Point at) {
        final var scale = scale();
        final var x = at.x();
        final var y = at.y();
        final var w = box.width();
        final var h = box.height();
        g.setFill(Color.BLACK.deriveColor(0, 1, 1, 0.35));
        g.fillRoundRect(px(x + 0.8), py(y - 0.4), (w - 1.2) * scale, (h + 1.2) * scale, 0.8 * scale, 0.8 * scale);
        g.setFill(this.chipColor.getValue());
        g.fillRoundRect(px(x + 0.6), py(y - 0.6), (w - 1.2) * scale, (h + 1.2) * scale, 0.8 * scale, 0.8 * scale);
        final var left = x + 1.2;
        final var top = y;
        final var width = w - 2.4;
        g.setFill(this.glassBoxBoardColor.getValue());
        g.fillRoundRect(px(left), py(top), width * scale, h * scale, 0.5 * scale, 0.5 * scale);

        // label tab above the frame
        final var label = "▾ " + Messages.format("board.glassBox", box.chip().id().toUpperCase(Locale.ROOT),
                box.inside().circuit().name());
        final var tabWidth = label.length() * 0.48 + 1;
        g.setFill(this.chipColor.getValue());
        g.fillRoundRect(px(x + 0.6), py(y - 2.4), tabWidth * scale, 1.6 * scale, 0.4 * scale, 0.4 * scale);
        text(g, label, x + 1.1, y - 1.6, 0.75, this.goldColor, TextAlignment.LEFT, true);

        // the inside, clipped to the window
        final var ox = x + GLASS_BOX_MARGIN - box.minX();
        final var oy = y + GLASS_BOX_MARGIN - box.minY();
        g.save();
        g.beginPath();
        g.rect(px(left), py(top), width * scale, h * scale);
        g.clip();
        final var size = Math.max(1, scale / 12);
        g.setFill(this.boardColor.getValue());
        for (var gx = Math.ceil(left); gx <= left + width; gx++) {
            for (var gy = top; gy <= top + h; gy++) {
                g.fillRect(px(gx) - size / 2, py(gy) - size / 2, size, size);
            }
        }
        this.prefix = box.chip().id() + "/";
        final var inside = box.inside();
        for (final var pin : inside.circuit().components()) {
            if (isPin(pin)) {
                drawBondTrace(g, box, pin, x, y, ox, oy);
            }
        }
        final var savedX = this.offsetX;
        final var savedY = this.offsetY;
        this.offsetX += ox * scale;
        this.offsetY += oy * scale;
        try {
            for (final var wire : inside.circuit().wires()) {
                drawWire(g, wire, inside.route(wire));
            }
            for (final var junction : inside.circuit().junctions()) {
                drawVia(g, junction);
            }
            for (final var component : inside.circuit().components()) {
                if (!isPin(component)) {
                    drawComponent(g, inside, component);
                }
            }
        } finally {
            this.offsetX = savedX;
            this.offsetY = savedY;
            this.prefix = "";
            g.restore();
        }
        g.setStroke(this.goldColor.getValue());
        g.setLineWidth(Math.max(1, 0.12 * scale));
        g.strokeRoundRect(px(left), py(top), width * scale, h * scale, 0.5 * scale, 0.5 * scale);

        // bond pads where the outer traces end
        for (final var pad : box.footprint().pads()) {
            final var padX = pad.output() ? x + w : x;
            final var bondX = pad.output() ? left + width : left;
            final var padY = y + pad.y();
            lead(g, padX, padY, bondX, padY);
            final var half = 0.35;
            g.setFill(this.goldColor.getValue());
            g.fillRect(px(bondX - half), py(padY - half), 2 * half * scale, 2 * half * scale);
            text(g, pad.pin(), pad.output() ? bondX - 0.6 : bondX + 0.6, padY - 0.6, 0.6, this.goldColor,
                    pad.output() ? TextAlignment.RIGHT : TextAlignment.LEFT, false);
        }
    }

    /// Draws the trace from the bond pad of a pin to where the pin is inside.
    private void drawBondTrace(final GraphicsContext g, final GlassBox box, final Component pin, final int x,
            final int y, final int ox, final int oy) {
        final var input = pin.primitive().orElseThrow() == PrimitiveType.INPUT_PIN;
        final var end = new Endpoint.PinEnd(pin.id(), input ? "Y" : "A");
        final var pad = box.footprint().pad(Circuit.pinName(pin));
        final var inner = box.inside().position(end);
        if (pad.isEmpty() || inner.isEmpty()) {
            return;
        }
        final var bond = new Point(input ? x + 1 : x + box.width() - 1, y + pad.get().y());
        final var target = new Point(inner.get().x() + ox, inner.get().y() + oy);
        final var route = input ? Editor.route(bond, List.of(), target, true, false)
                : Editor.route(target, List.of(), bond, false, true);
        drawTrace(g, route, value(end), this.viewModel.isOscillating(this.prefix, end), false);
    }

    private Logic value(final Endpoint endpoint) {
        return this.viewModel.value(this.prefix, endpoint);
    }

    private boolean openInput(final String component, final String pin) {
        return !this.glyph && this.viewModel.isOpenInput(this.prefix, component, pin);
    }

    private boolean selected(final String id) {
        return this.prefix.isEmpty() && this.viewModel.isSelected(id);
    }

    /// Draws a tile of the glass weave that shows through the solder mask: faint diagonal threads and a fine grain.
    private static Image maskTexture() {
        final var random = new Random(1);
        final var image = new WritableImage(TEXTURE_SIZE, TEXTURE_SIZE);
        final var writer = image.getPixelWriter();
        for (var x = 0; x < TEXTURE_SIZE; x++) {
            for (var y = 0; y < TEXTURE_SIZE; y++) {
                // the threads cross at right angles, at 45° to the edges; the offset keeps the operands positive
                final var warp = (x + y) / THREAD_WIDTH % 2 == 0;
                final var weft = (x - y + TEXTURE_SIZE) / THREAD_WIDTH % 2 == 0;
                final var grain = random.nextDouble();
                writer.setColor(x, y, warp == weft ? Color.WHITE.deriveColor(0, 1, 1, 0.018 + grain * 0.02)
                        : Color.BLACK.deriveColor(0, 1, 1, 0.03 + grain * 0.03));
            }
        }
        return image;
    }

    private void drawGrid(final GraphicsContext g, final double width, final double height) {
        final var scale = scale();
        if (scale < 6) {
            return;
        }
        g.setFill(color(this.silkscreenColor).deriveColor(0, 1, 1, 0.12));
        final var size = Math.max(1, scale / 12);
        for (var x = Math.ceil(gridX(0)); x <= gridX(width); x++) {
            for (var y = Math.ceil(gridY(0)); y <= gridY(height); y++) {
                g.fillRect(px(x) - size / 2, py(y) - size / 2, size, size);
            }
        }
    }

    private void drawWire(final GraphicsContext g, final Wire wire, final List<Point> route) {
        drawTrace(g, route, value(wire.from()), this.viewModel.isOscillating(this.prefix, wire.from()),
                this.prefix.isEmpty() && this.viewModel.isSelected(wire));
    }

    private void drawTrace(final GraphicsContext g, final List<Point> route, final Logic value,
            final boolean oscillating, final boolean selected) {
        if (route.size() < 2) {
            return;
        }
        final var scale = scale();
        if (selected) {
            g.setStroke(color(this.selectionColor).deriveColor(0, 1, 1, 0.5));
            g.setLineWidth(0.6 * scale);
            g.setLineDashes();
            tracePath(g, route);
        }
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);
        if (oscillating || value == Logic.UNKNOWN) {
            g.setStroke(oscillating && this.now / BLINK % 2 == 0
                    ? color(this.unknownColor).deriveColor(0, 1, 1, 0.3) : this.unknownColor.getValue());
            g.setLineWidth(0.16 * scale);
            g.setLineDashes(0.5 * scale, 0.4 * scale);
            tracePath(g, route);
            g.setLineDashes();
        } else if (value == Logic.ONE) {
            // the glow of the lit copper, then the copper bed under it, then the trace itself
            g.setStroke(color(this.highColor).deriveColor(0, 1, 1, 0.22));
            g.setLineWidth(0.75 * scale);
            tracePath(g, route);
            g.setStroke(color(this.highColor).deriveColor(0, 1, 0.5, 0.6));
            g.setLineWidth(0.48 * scale);
            tracePath(g, route);
            g.setStroke(this.highColor.getValue());
            g.setLineWidth(0.28 * scale);
            tracePath(g, route);
        } else {
            // copper under the mask stands out a little: a shadow below, the trace, a light edge on top
            g.save();
            g.translate(0.04 * scale, 0.05 * scale);
            g.setStroke(Color.BLACK.deriveColor(0, 1, 1, 0.35));
            g.setLineWidth(0.22 * scale);
            tracePath(g, route);
            g.restore();
            g.setStroke(this.lowColor.getValue());
            g.setLineWidth(0.2 * scale);
            tracePath(g, route);
            g.save();
            g.translate(-0.02 * scale, -0.03 * scale);
            g.setStroke(color(this.lowColor).deriveColor(0, 0.8, 1.35, 0.55));
            g.setLineWidth(0.07 * scale);
            tracePath(g, route);
            g.restore();
        }
    }

    /// Strokes a path with its corners cut at 45°, like a trace on a board.
    private void tracePath(final GraphicsContext g, final List<Point> route) {
        final var cut = 0.6;
        g.beginPath();
        g.moveTo(px(route.getFirst().x()), py(route.getFirst().y()));
        for (var index = 1; index < route.size() - 1; index++) {
            final var a = route.get(index - 1);
            final var b = route.get(index);
            final var c = route.get(index + 1);
            final var lengthIn = Math.hypot(b.x() - a.x(), b.y() - a.y());
            final var lengthOut = Math.hypot(c.x() - b.x(), c.y() - b.y());
            final var k = Math.min(cut, Math.min(lengthIn, lengthOut) / 2);
            g.lineTo(px(b.x() - (b.x() - a.x()) / lengthIn * k), py(b.y() - (b.y() - a.y()) / lengthIn * k));
            g.lineTo(px(b.x() + (c.x() - b.x()) / lengthOut * k), py(b.y() + (c.y() - b.y()) / lengthOut * k));
        }
        g.lineTo(px(route.getLast().x()), py(route.getLast().y()));
        g.stroke();
    }

    private void drawVia(final GraphicsContext g, final Junction junction) {
        final var end = new Endpoint.JunctionEnd(junction.id());
        final var r = 0.42 * scale();
        final var x = px(junction.x());
        final var y = py(junction.y());
        g.setFill(valueColor(value(end)));
        g.fillOval(x - r, y - r, 2 * r, 2 * r);
        g.setFill(color(this.boardColor).darker().darker());
        g.fillOval(x - r / 2.5, y - r / 2.5, r / 1.25, r / 1.25);
        if (selected(junction.id())) {
            g.setStroke(this.selectionColor.getValue());
            g.setLineWidth(1.5);
            g.setLineDashes(3, 3);
            g.strokeOval(x - 1.5 * r, y - 1.5 * r, 3 * r, 3 * r);
            g.setLineDashes();
        }
    }

    private void drawComponent(final GraphicsContext g, final Editor editor, final Component component) {
        final var footprint = editor.footprint(component);
        final var x = component.x();
        final var y = component.y();
        final var type = component.primitive();
        if (type.isEmpty()) {
            drawChip(g, component, footprint, editor.definition(component).map(c -> c.name()).orElse("?"));
        } else {
            switch (type.get()) {
                case NOT, AND, OR, NAND, NOR, XOR -> drawGate(g, component, footprint, type.get());
                case SWITCH -> drawSwitch(g, component);
                case BUTTON -> drawButton(g, component);
                case CLOCK -> drawClock(g, component);
                case CONSTANT -> drawConstant(g, component);
                case LED -> drawLed(g, component);
                case SEVEN_SEGMENT -> drawSevenSegment(g, component, footprint);
                case INPUT_PIN, OUTPUT_PIN -> drawHeader(g, component, footprint, type.get());
                case NOTE -> drawNote(g, component, footprint);
                case PROBE -> drawProbe(g, component);
                case TRAFFIC_LIGHT -> drawTrafficLight(g, component);
                case POWER_ON_RESET -> drawPowerOnReset(g, component);
                case ROM -> drawChip(g, component, footprint, Messages.format("board.rom",
                        1 << Footprint.addressBits(component), Footprint.dataBits(component)));
                case DOT_MATRIX -> drawDotMatrix(g, component, footprint);
                default -> throw new IllegalStateException(type.get().name());
            }
        }
        for (final var pad : footprint.pads()) {
            drawPad(g, component, pad);
        }
        if (selected(component.id())) {
            drawSelection(g, x, y - (type.isPresent() && type.get().isGate() ? 1 : 0), footprint.width(),
                    footprint.height() + (type.isPresent() && type.get().isGate() ? 1 : 0));
        }
    }

    private void drawGate(final GraphicsContext g, final Component component, final Footprint footprint,
            final PrimitiveType type) {
        final var x = component.x();
        final var y = component.y();
        drawLeads(g, component, footprint, 1);
        drawBody(g, x + 1, y, footprint.width() - 2, footprint.height());
        final var qualifier = switch (type) {
            case NOT -> "1";
            case AND, NAND -> "&";
            case OR, NOR -> "≥1";
            case XOR -> "=1";
            default -> "";
        };
        text(g, qualifier, x + footprint.width() / 2.0, y + footprint.height() / 2.0, 1.1, this.markingColor,
                TextAlignment.CENTER, true);
        if (type == PrimitiveType.NOT || type == PrimitiveType.NAND || type == PrimitiveType.NOR) {
            final var r = 0.28 * scale();
            final var out = footprint.pad("Y").orElseThrow();
            g.setStroke(this.markingColor.getValue());
            g.setLineWidth(Math.max(1, 0.08 * scale()));
            g.strokeOval(px(x + footprint.width() - 1) - r * 1.1, py(y + out.y()) - r, 2 * r, 2 * r);
        }
        designator(g, component, x + 1, y - 0.15);
    }

    private void drawChip(final GraphicsContext g, final Component component, final Footprint footprint,
            final String name) {
        final var x = component.x();
        final var y = component.y();
        drawLeads(g, component, footprint, 1);
        drawBody(g, x + 1, y, footprint.width() - 2, footprint.height());
        final var scale = scale();
        g.setFill(color(this.chipColor).darker());
        g.fillArc(px(x + footprint.width() / 2.0) - 0.4 * scale, py(y) - 0.4 * scale, 0.8 * scale, 0.8 * scale,
                180, 180, ArcType.CHORD);
        g.fillOval(px(x + 1.35) - 0.12 * scale, py(y + 0.35) - 0.12 * scale, 0.24 * scale, 0.24 * scale);
        if (this.glyph) {
            // a picture in the palette is too small for the markings
            return;
        }
        for (final var pad : footprint.pads()) {
            text(g, pad.pin(), x + (pad.output() ? footprint.width() - 1.3 : 1.3), y + pad.y(), 0.6,
                    this.markingColor, pad.output() ? TextAlignment.RIGHT : TextAlignment.LEFT, false);
        }
        // the name goes between the pin names, broken into lines and made smaller if it is too long
        final var fitted = fitName(name, footprint.width() - CHIP_NAME_MARGIN, footprint.height() - 1);
        final var lineHeight = fitted.size() * LINE_SPACING;
        for (var i = 0; i < fitted.lines().size(); i++) {
            text(g, fitted.lines().get(i), x + footprint.width() / 2.0,
                    y + (footprint.height() - lineHeight * fitted.lines().size()) / 2.0 + lineHeight * (i + 0.5),
                    fitted.size(), this.markingColor, TextAlignment.CENTER, true);
        }
        designator(g, component, x + 1, y - 0.15);
    }

    /// A name broken into lines that fit a width.
    ///
    /// @param lines the lines
    /// @param size  the font size in grid units
    private record FittedName(List<String> lines, double size) {
    }

    /// Breaks a name into lines at spaces and after hyphens and makes it smaller until it fits.
    private FittedName fitName(final String name, final double width, final double height) {
        // a part that ends with a hyphen is joined to the next one without a space
        final var words = name.strip().split("\\s+|(?<=-)");
        var size = CHIP_NAME_SIZE;
        while (true) {
            // measured at a hundred times the size, as tiny fonts are measured imprecisely
            final var font = Font.font("System", FontWeight.BOLD, size * MEASURE_SCALE);
            final var limit = width * MEASURE_SCALE;
            final var lines = new ArrayList<String>();
            var widest = 0.0;
            for (final var word : words) {
                final var joined = lines.isEmpty() ? word
                        : lines.getLast() + (lines.getLast().endsWith("-") ? "" : " ") + word;
                if (!lines.isEmpty() && textWidth(joined, font) <= limit) {
                    lines.set(lines.size() - 1, joined);
                } else {
                    lines.add(word);
                }
                widest = Math.max(widest, textWidth(lines.getLast(), font));
            }
            if (size <= MIN_CHIP_NAME_SIZE || widest <= limit && lines.size() * size * LINE_SPACING <= height) {
                return new FittedName(lines, size);
            }
            size = Math.max(MIN_CHIP_NAME_SIZE, size * 0.9);
        }
    }

    private static double textWidth(final String text, final Font font) {
        final var measured = new Text(text);
        measured.setFont(font);
        return measured.getLayoutBounds().getWidth();
    }

    private void drawSwitch(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var on = value(new Endpoint.PinEnd(component.id(), "Y")) == Logic.ONE;
        lead(g, x + 3, y + 1, x + 4, y + 1);
        drawBody(g, x, y + 0.2, 3, 1.6);
        g.setFill(color(this.chipColor).interpolate(Color.BLACK, 0.5));
        g.fillRoundRect(px(x + 0.25), py(y + 0.45), 2.5 * scale(), 1.1 * scale(), 0.2 * scale(), 0.2 * scale());
        final var knob = color(this.leadColor);
        final var knobTop = py(y + 0.5);
        g.setFill(new LinearGradient(0, knobTop, 0, knobTop + scale(), false, CycleMethod.NO_CYCLE,
                new Stop(0, knob.interpolate(Color.WHITE, 0.5)), new Stop(1, knob.darker())));
        g.fillRoundRect(px(x + (on ? 1.6 : 0.3)), knobTop, 1.1 * scale(), scale(), 0.2 * scale(), 0.2 * scale());
        designator(g, component, x, y - 0.15);
    }

    private void drawButton(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var on = value(new Endpoint.PinEnd(component.id(), "Y")) == Logic.ONE;
        lead(g, x + 3, y + 1, x + 4, y + 1);
        metalCan(g, x + 0.2, y, 2.6, 2, 0.1);
        final var r = (on ? 0.68 : 0.75) * scale();
        final var cap = color(this.chipColor);
        g.setFill(new RadialGradient(0, 0, px(x + 1.5) - r * 0.25, py(y + 1) - r * 0.3, r * 1.4, false,
                CycleMethod.NO_CYCLE, new Stop(0, cap.interpolate(Color.WHITE, on ? 0.15 : 0.25)), new Stop(1, cap)));
        g.fillOval(px(x + 1.5) - r, py(y + 1) - r, 2 * r, 2 * r);
        g.setStroke(Color.BLACK);
        g.setLineWidth(0.8);
        g.strokeOval(px(x + 1.5) - r, py(y + 1) - r, 2 * r, 2 * r);
        designator(g, component, x, y - 0.15);
    }

    private void drawClock(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        lead(g, x + 4, y + 2, x + 5, y + 2);
        metalCan(g, x, y, 4, 4, 0.3);
        g.setStroke(this.chipColor.getValue());
        g.setLineWidth(Math.max(1, 0.1 * scale()));
        g.beginPath();
        g.moveTo(px(x + 0.6), py(y + 1.8));
        for (final var step : SQUARE_WAVE) {
            g.lineTo(px(x + step[0]), py(y + step[1]));
        }
        g.stroke();
        text(g, component.property("frequency").orElse("1") + " Hz", x + 2, y + 3, 0.65, this.chipColor,
                TextAlignment.CENTER, true);
        designator(g, component, x, y - 0.15);
    }

    private void drawConstant(final GraphicsContext g, final Component component) {
        final var one = "1".equals(component.property("value").orElse("0").strip());
        text(g, one ? "+5V" : "GND", component.x() + 1.2, component.y() + 1, 0.8, this.silkscreenColor,
                TextAlignment.CENTER, true);
        lead(g, component.x() + 2.4, component.y() + 1, component.x() + 3, component.y() + 1);
    }

    /// A traffic light: lamps one above the other in a dark housing, each with a hood, lit while its input is 1.
    private void drawTrafficLight(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var lamps = PrimitiveType.TRAFFIC_LIGHT.inputs(Footprint.lamps(component));
        for (var index = 0; index < lamps.size(); index++) {
            lead(g, x, y + 1 + 2 * index, x + 1, y + 1 + 2 * index);
        }
        molded(g, x + 1, y + 0.1, 3, 2 * lamps.size() - 0.2, 0.5, color(this.chipColor));
        final var r = 0.72 * scale();
        for (var index = 0; index < lamps.size(); index++) {
            final var pin = lamps.get(index);
            final var on = value(new Endpoint.PinEnd(component.id(), pin)) == Logic.ONE;
            final var base = color(switch (pin) {
                case "R" -> this.redColor;
                case "Y" -> this.yellowColor;
                default -> this.greenColor;
            });
            final var cx = px(x + 2.5);
            final var cy = py(y + 1 + 2 * index);
            if (on) {
                g.setFill(base.deriveColor(0, 1, 1, 0.3));
                g.fillOval(cx - r * 1.6, cy - r * 1.6, 3.2 * r, 3.2 * r);
            }
            g.setFill(on ? base : base.deriveColor(0, 1, 0.3, 1));
            g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
            g.setFill(Color.WHITE.deriveColor(0, 1, 1, on ? 0.6 : 0.2));
            g.fillOval(cx - 0.55 * r, cy - 0.65 * r, 0.6 * r, 0.6 * r);
            // the hood above the lamp
            g.setStroke(Color.BLACK.deriveColor(0, 1, 1, 0.6));
            g.setLineWidth(Math.max(1, 0.12 * scale()));
            g.strokeArc(cx - r * 1.15, cy - r * 1.15, 2.3 * r, 2.3 * r, 20, 140, ArcType.OPEN);
        }
        if (!this.glyph) {
            text(g, component.id().toUpperCase(Locale.ROOT), x + 4.4, y + 1, 0.75, this.silkscreenColor,
                    TextAlignment.LEFT, true);
        }
    }

    /// A power-on reset: a small chip marked with a falling edge and RST.
    private void drawPowerOnReset(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        lead(g, x + 3.2, y + 1, x + 4, y + 1);
        drawBody(g, x + 0.2, y + 0.2, 3, 1.6);
        text(g, "RST", x + 1.7, y + 1, 0.65, this.markingColor, TextAlignment.CENTER, true);
        if (!this.glyph) {
            text(g, component.id().toUpperCase(Locale.ROOT), x + 1.7, y - 0.5, 0.75, this.silkscreenColor,
                    TextAlignment.CENTER, true);
        }
    }

    private void drawLed(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var on = value(new Endpoint.PinEnd(component.id(), "A")) == Logic.ONE;
        final var base = color(switch (component.property("color").orElse("red")) {
            case "green" -> this.greenColor;
            case "yellow" -> this.yellowColor;
            default -> this.redColor;
        });
        lead(g, x, y + 1, x + 0.9, y + 1);
        final var r = 0.9 * scale();
        final var cx = px(x + 1.9);
        final var cy = py(y + 1);
        g.setStroke(this.silkscreenColor.getValue());
        g.setLineWidth(1);
        g.strokeOval(cx - r * 1.2, cy - r * 1.2, 2.4 * r, 2.4 * r);
        if (on) {
            g.setFill(base.deriveColor(0, 1, 1, 0.3));
            g.fillOval(cx - r * 1.8, cy - r * 1.8, 3.6 * r, 3.6 * r);
        }
        g.setFill(on ? base : base.deriveColor(0, 1, 0.35, 1));
        g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
        g.setStroke(Color.BLACK.deriveColor(0, 1, 1, 0.4));
        g.setLineWidth(1);
        g.strokeOval(cx - r, cy - r, 2 * r, 2 * r);
        final var shine = 0.35 * r;
        g.setFill(Color.WHITE.deriveColor(0, 1, 1, on ? 0.75 : 0.25));
        g.fillOval(cx - 0.3 * r - shine, cy - 0.4 * r - shine, 2 * shine, 2 * shine);
        // beside the LED, where no wire ever is: above it, the designator would look like the one of an LED above
        if (!this.glyph) {
            text(g, component.id().toUpperCase(Locale.ROOT), x + 3.3, y + 1, 0.75, this.silkscreenColor,
                    TextAlignment.LEFT, true);
        }
    }

    private void drawSevenSegment(final GraphicsContext g, final Component component, final Footprint footprint) {
        final var x = component.x();
        final var y = component.y();
        drawLeads(g, component, footprint, 1);
        drawBody(g, x + 1, y, footprint.width() - 1, footprint.height());
        final var left = x + 2.2;
        final var right = x + 4.8;
        final var top = y + 1.2;
        final var middle = y + footprint.height() / 2.0;
        final var bottom = y + footprint.height() - 1.2;
        final double[][] segments = {
            {left, top, right, top}, {right, top, right, middle}, {right, middle, right, bottom},
            {left, bottom, right, bottom}, {left, middle, left, bottom}, {left, top, left, middle},
            {left, middle, right, middle}};
        final var lit = color(this.redColor);
        g.setLineCap(StrokeLineCap.ROUND);
        for (var index = 0; index < segments.length; index++) {
            final var on = segmentOn(component, footprint.pads().get(index).pin());
            final var s = segments[index];
            if (on) {
                g.setStroke(lit.deriveColor(0, 1, 1, 0.3));
                g.setLineWidth(0.6 * scale());
                g.strokeLine(px(s[0]), py(s[1]), px(s[2]), py(s[3]));
            }
            g.setStroke(on ? lit : lit.deriveColor(0, 1, 0.25, 1));
            g.setLineWidth(0.3 * scale());
            g.strokeLine(px(s[0]), py(s[1]), px(s[2]), py(s[3]));
        }
        final var dot = segmentOn(component, "dp");
        g.setFill(dot ? lit : lit.deriveColor(0, 1, 0.25, 1));
        final var r = 0.18 * scale();
        g.fillOval(px(right + 0.5) - r, py(bottom) - r, 2 * r, 2 * r);
        designator(g, component, x + 1, y - 0.15);
    }

    /// A dot matrix display: round dots in a dark housing, lit while their row and column are 1 and for a short time
    /// after; the left column is the highest one.
    private void drawDotMatrix(final GraphicsContext g, final Component component, final Footprint footprint) {
        final var x = component.x();
        final var y = component.y();
        drawLeads(g, component, footprint, 1);
        molded(g, x + 1, y, footprint.width() - 1, footprint.height(), 0.3, color(this.chipColor).darker());
        final var columns = Footprint.matrixColumns(component);
        final var rows = Footprint.matrixRows(component);
        final var pitch = Math.min((footprint.width() - 2.0) / columns, (footprint.height() - 1.0) / rows);
        final var left = x + 1 + (footprint.width() - 1 - pitch * columns) / 2.0;
        final var top = y + (footprint.height() - pitch * rows) / 2.0;
        final var base = color(switch (component.property("color").orElse("red")) {
            case "green" -> this.greenColor;
            case "yellow" -> this.yellowColor;
            default -> this.redColor;
        });
        final var r = 0.36 * pitch * scale();
        for (var row = 0; row < rows; row++) {
            for (var column = 0; column < columns; column++) {
                final var on = !this.glyph && this.viewModel.glows(this.prefix, component.id(), row,
                        columns - 1 - column);
                final var cx = px(left + pitch * (column + 0.5));
                final var cy = py(top + pitch * (row + 0.5));
                if (on) {
                    g.setFill(base.deriveColor(0, 1, 1, 0.3));
                    g.fillOval(cx - r * 1.5, cy - r * 1.5, 3 * r, 3 * r);
                }
                g.setFill(on ? base : base.deriveColor(0, 1, 0.25, 1));
                g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
            }
        }
        designator(g, component, x + 1, y - 0.15);
    }

    private boolean segmentOn(final Component component, final String pin) {
        return value(new Endpoint.PinEnd(component.id(), pin)) == Logic.ONE;
    }

    private void drawHeader(final GraphicsContext g, final Component component, final Footprint footprint,
            final PrimitiveType type) {
        final var x = component.x();
        final var y = component.y();
        final var input = type == PrimitiveType.INPUT_PIN;
        final var pinX = input ? x + 3 : x + 1;
        lead(g, input ? x + 3 : x, y + 1, input ? x + 4 : x + 1, y + 1);
        final var size = 0.9 * scale();
        g.setFill(this.chipColor.getValue());
        g.fillRect(px(pinX) - size * 0.7, py(y + 1) - size * 0.7, size * 1.4, size * 1.4);
        final var gold = color(this.goldColor);
        final var corner = px(pinX) - size / 3;
        g.setFill(new LinearGradient(corner, py(y + 1) - size / 3, corner + size / 1.5, py(y + 1) + size / 3, false,
                CycleMethod.NO_CYCLE, new Stop(0, gold.interpolate(Color.WHITE, 0.5)), new Stop(0.5, gold),
                new Stop(1, gold.darker())));
        g.fillRect(corner, py(y + 1) - size / 3, size / 1.5, size / 1.5);
        text(g, component.property("name").orElse(component.id()), input ? x + 1.9 : x + 2.1, y + 1, 0.8,
                this.silkscreenColor, input ? TextAlignment.RIGHT : TextAlignment.LEFT, true);
    }

    /// A test point: a gold loop to hook a probe to, with the name of its row in the analyzer beside it.
    private void drawProbe(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        lead(g, x, y + 1, x + 1.2, y + 1);
        final var r = 0.7 * scale();
        final var cx = px(x + 1.9);
        final var cy = py(y + 1);
        final var gold = color(this.goldColor);
        g.setStroke(gold.darker());
        g.setLineWidth(Math.max(1, 0.32 * scale()));
        g.strokeOval(cx - r, cy - r, 2 * r, 2 * r);
        g.setStroke(gold.interpolate(Color.WHITE, 0.4));
        g.setLineWidth(Math.max(1, 0.14 * scale()));
        g.strokeArc(cx - r, cy - r, 2 * r, 2 * r, 60, 120, ArcType.OPEN);
        if (!this.glyph) {
            text(g, component.property("name").orElse(component.id()), x + 3.3, y + 1, 0.75, this.silkscreenColor,
                    TextAlignment.LEFT, true);
        }
    }

    private void drawNote(final GraphicsContext g, final Component component, final Footprint footprint) {
        final var x = component.x();
        final var y = component.y();
        text(g, component.property("text").orElse(""), x + 0.5, y + 1, 0.8, this.silkscreenColor,
                TextAlignment.LEFT, false);
        g.setStroke(this.silkscreenColor.getValue());
        g.setLineWidth(1);
        final var m = 0.4;
        final var w = footprint.width();
        final var h = footprint.height();
        for (final var corner : new double[][] {{0, 0, 1, 1}, {w, 0, -1, 1}, {0, h, 1, -1}, {w, h, -1, -1}}) {
            g.strokeLine(px(x + corner[0]), py(y + corner[1]), px(x + corner[0] + corner[2] * m),
                    py(y + corner[1]));
            g.strokeLine(px(x + corner[0]), py(y + corner[1]), px(x + corner[0]),
                    py(y + corner[1] + corner[3] * m));
        }
    }

    private void drawLeads(final GraphicsContext g, final Component component, final Footprint footprint,
            final double length) {
        for (final var pad : footprint.pads()) {
            final var x = component.x() + pad.x();
            final var y = component.y() + pad.y();
            lead(g, x, y, pad.output() ? x - length : x + length, y);
        }
    }

    private void lead(final GraphicsContext g, final double x1, final double y1, final double x2, final double y2) {
        // a tinned lead is round: light along its middle, darker towards its edges
        final var half = 0.15 * scale();
        final var horizontal = y1 == y2;
        final var base = color(this.leadColor);
        g.setStroke(new LinearGradient(horizontal ? 0 : px(x1) - half, horizontal ? py(y1) - half : 0,
                horizontal ? 0 : px(x1) + half, horizontal ? py(y1) + half : 0, false, CycleMethod.NO_CYCLE,
                new Stop(0, base.brighter()), new Stop(0.45, base), new Stop(1, base.darker())));
        g.setLineCap(StrokeLineCap.BUTT);
        g.setLineWidth(0.3 * scale());
        g.strokeLine(px(x1), py(y1), px(x2), py(y2));
    }

    private void drawBody(final GraphicsContext g, final double x, final double y, final double width,
            final double height) {
        molded(g, x, y, width, height, 0.3, color(this.chipColor));
    }

    /// Draws a molded or pressed body: a soft shadow below it, a light top edge fading into a dark bottom, a black
    /// outline and a faint rim.
    private void molded(final GraphicsContext g, final double x, final double y, final double width,
            final double height, final double radius, final Color base) {
        final var scale = scale();
        final var left = px(x);
        final var top = py(y);
        final var w = width * scale;
        final var h = height * scale;
        final var arc = 2 * radius * scale;
        g.setFill(Color.BLACK.deriveColor(0, 1, 1, 0.35));
        g.fillRoundRect(left + 0.12 * scale, top + 0.2 * scale, w, h, arc, arc);
        g.setFill(new LinearGradient(0, top, 0, top + h, false, CycleMethod.NO_CYCLE,
                new Stop(0, base.interpolate(Color.WHITE, 0.14)), new Stop(Math.min(0.3, 0.5 / height), base),
                new Stop(1, base.interpolate(Color.BLACK, 0.3))));
        g.fillRoundRect(left, top, w, h, arc, arc);
        g.setStroke(Color.BLACK);
        g.setLineWidth(0.8);
        g.strokeRoundRect(left, top, w, h, arc, arc);
        g.setStroke(Color.WHITE.deriveColor(0, 1, 1, 0.06));
        g.strokeRoundRect(left + 0.1 * scale, top + 0.1 * scale, w - 0.2 * scale, h - 0.2 * scale, arc * 0.7,
                arc * 0.7);
    }

    /// Draws a metal can: shiny at the top left, darker at the bottom right, with a highlight along its rim.
    private void metalCan(final GraphicsContext g, final double x, final double y, final double width,
            final double height, final double radius) {
        final var scale = scale();
        final var left = px(x);
        final var top = py(y);
        final var w = width * scale;
        final var h = height * scale;
        final var arc = 2 * radius * scale;
        final var metal = color(this.leadColor);
        g.setFill(Color.BLACK.deriveColor(0, 1, 1, 0.35));
        g.fillRoundRect(left + 0.12 * scale, top + 0.2 * scale, w, h, arc, arc);
        g.setFill(new LinearGradient(left, top, left + w, top + h, false, CycleMethod.NO_CYCLE,
                new Stop(0, metal.interpolate(Color.WHITE, 0.6)), new Stop(0.5, metal),
                new Stop(1, metal.darker())));
        g.fillRoundRect(left, top, w, h, arc, arc);
        g.setStroke(metal.darker().darker());
        g.setLineWidth(0.8);
        g.strokeRoundRect(left, top, w, h, arc, arc);
        g.setStroke(Color.WHITE.deriveColor(0, 1, 1, 0.55));
        final var inset = 0.25 * scale;
        g.strokeRoundRect(left + inset, top + inset, w - 2 * inset, h - 2 * inset, arc * 0.6, arc * 0.6);
    }

    private void drawPad(final GraphicsContext g, final Component component, final Footprint.Pad pad) {
        final var x = px(component.x() + pad.x());
        final var y = py(component.y() + pad.y());
        final var size = 0.42 * scale();
        final var tin = color(this.leadColor);
        g.setFill(new RadialGradient(0, 0, x - size * 0.15, y - size * 0.2, size * 0.7, false, CycleMethod.NO_CYCLE,
                new Stop(0, Color.WHITE), new Stop(0.45, tin), new Stop(1, tin.darker())));
        g.fillRoundRect(x - size / 2, y - size / 2, size, size, size / 3, size / 3);
        g.setStroke(tin.darker().darker());
        g.setLineWidth(0.6);
        g.strokeRoundRect(x - size / 2, y - size / 2, size, size, size / 3, size / 3);
        if (!pad.output() && openInput(component.id(), pad.pin())) {
            g.setStroke(this.unknownColor.getValue());
            g.setLineWidth(Math.max(1.5, 0.08 * scale()));
            g.strokeOval(x - size, y - size, 2 * size, 2 * size);
        }
    }

    private void drawSelection(final GraphicsContext g, final double x, final double y, final double width,
            final double height) {
        final var margin = 0.3;
        final var left = px(x - margin);
        final var top = py(y - margin);
        final var w = (width + 2 * margin) * scale();
        final var h = (height + 2 * margin) * scale();
        g.setStroke(this.selectionColor.getValue());
        g.setLineWidth(1.5);
        g.setLineDashes(5, 4);
        g.strokeRect(left, top, w, h);
        g.setLineDashes();
        g.setFill(this.selectionColor.getValue());
        final var handle = 5.0;
        for (final var corner : new double[][] {{left, top}, {left + w, top}, {left, top + h}, {left + w, top + h}}) {
            g.fillRect(corner[0] - handle / 2, corner[1] - handle / 2, handle, handle);
        }
    }

    private void drawPreview(final GraphicsContext g, final List<Stretch> stretches) {
        final var preview = this.viewModel.wirePreview().stream().map(p -> map(p, stretches)).toList();
        if (preview.size() >= 2) {
            g.setStroke(this.selectionColor.getValue());
            g.setLineWidth(0.18 * scale());
            g.setLineDashes(0.5 * scale(), 0.35 * scale());
            tracePath(g, preview);
            g.setLineDashes();
        }
        final var rubberBand = this.viewModel.rubberBand().map(b -> new double[] {mapX(b[0], stretches),
            mapY(b[1], stretches), mapX(b[2], stretches), mapY(b[3], stretches)});
        rubberBand.ifPresent(band -> {
            final var left = px(Math.min(band[0], band[2]));
            final var top = py(Math.min(band[1], band[3]));
            final var w = Math.abs(band[2] - band[0]) * scale();
            final var h = Math.abs(band[3] - band[1]) * scale();
            g.setFill(color(this.selectionColor).deriveColor(0, 1, 1, 0.12));
            g.fillRect(left, top, w, h);
            g.setStroke(this.selectionColor.getValue());
            g.setLineWidth(1);
            g.setLineDashes(4, 3);
            g.strokeRect(left, top, w, h);
            g.setLineDashes();
        });
    }

    private void designator(final GraphicsContext g, final Component component, final double x, final double y) {
        if (this.glyph) {
            return;
        }
        g.setTextBaseline(VPos.BOTTOM);
        g.setTextAlign(TextAlignment.LEFT);
        g.setFont(Font.font("System", FontWeight.BOLD, 0.75 * scale()));
        g.setFill(this.silkscreenColor.getValue());
        g.fillText(component.id().toUpperCase(Locale.ROOT), px(x), py(y));
    }

    private void text(final GraphicsContext g, final String text, final double x, final double y,
            final double size, final StyleableProperty<Paint> paint, final TextAlignment alignment,
            final boolean bold) {
        g.setTextBaseline(VPos.CENTER);
        g.setTextAlign(alignment);
        // a picture in the palette is so small that its marking would be unreadable at scale
        final var points = this.glyph ? Math.max(MIN_GLYPH_FONT, size * scale()) : size * scale();
        g.setFont(Font.font("System", bold ? FontWeight.BOLD : FontWeight.NORMAL, points));
        g.setFill(paint.getValue());
        g.fillText(text, px(x), py(y));
    }

    private Color valueColor(final Logic value) {
        return switch (value) {
            case ONE -> color(this.highColor);
            case ZERO -> color(this.lowColor);
            case UNKNOWN -> color(this.unknownColor);
        };
    }

    private static Color color(final StyleableProperty<Paint> paint) {
        return paint.getValue() instanceof final Color c ? c : Color.GRAY;
    }
}
