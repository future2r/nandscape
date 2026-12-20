package name.ulbricht.nandscape.view;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javafx.animation.AnimationTimer;
import javafx.css.CssMetaData;
import javafx.css.Styleable;
import javafx.css.StyleableProperty;
import javafx.css.StyleablePropertyFactory;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Point;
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
    private static final double DEFAULT_ZOOM = 2;
    private static final double ZOOM_STEP = 1.1;
    /// The margin around the circuit when it is fitted into the window, in grid units.
    private static final double FIT_MARGIN = 3;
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
    private double zoom = DEFAULT_ZOOM;
    private double offsetX = GRID * DEFAULT_ZOOM;
    private double offsetY = GRID * DEFAULT_ZOOM;
    private boolean spaceDown;
    private boolean panning;
    private double panX;
    private double panY;
    private long now;

    /// Creates the board.
    ///
    /// @param viewModel the state of the board
    public BoardView(final BoardViewModel viewModel) {
        this.viewModel = viewModel;
        getStyleClass().add("board-view");
        setFocusTraversable(true);
        getChildren().add(this.canvas);
        viewModel.revisionProperty().subscribe(this::redraw);
        addEventHandler(MouseEvent.MOUSE_PRESSED, this::mousePressed);
        addEventHandler(MouseEvent.MOUSE_DRAGGED, this::mouseDragged);
        addEventHandler(MouseEvent.MOUSE_RELEASED, this::mouseReleased);
        addEventHandler(MouseEvent.MOUSE_MOVED, e -> viewModel.moved(gridX(e.getX()), gridY(e.getY())));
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
            type.ifPresent(t -> viewModel.drop(t, gridX(e.getX()), gridY(e.getY())));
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
            top = Math.min(top, component.y() - 1);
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
        left -= FIT_MARGIN;
        top -= FIT_MARGIN;
        right += FIT_MARGIN;
        bottom += FIT_MARGIN;
        final var width = Math.max(1, getWidth());
        final var height = Math.max(1, getHeight());
        this.zoom = Math.clamp(Math.min(width / ((right - left) * GRID), height / ((bottom - top) * GRID)),
                MIN_ZOOM, MAX_ZOOM);
        final var scale = GRID * this.zoom;
        this.offsetX = (width - (right + left) * scale) / 2;
        this.offsetY = (height - (bottom + top) * scale) / 2;
        redraw();
    }

    @Override
    protected void layoutChildren() {
        this.canvas.setWidth(getWidth());
        this.canvas.setHeight(getHeight());
        redraw();
    }

    // ---- input ----

    private void mousePressed(final MouseEvent e) {
        requestFocus();
        if (e.getButton() == MouseButton.MIDDLE || e.getButton() == MouseButton.PRIMARY && this.spaceDown) {
            this.panning = true;
            this.panX = e.getX();
            this.panY = e.getY();
        } else if (e.getButton() == MouseButton.PRIMARY) {
            this.viewModel.pressed(gridX(e.getX()), gridY(e.getY()), e.isShiftDown());
        }
    }

    private void mouseDragged(final MouseEvent e) {
        if (this.panning) {
            this.offsetX += e.getX() - this.panX;
            this.offsetY += e.getY() - this.panY;
            this.panX = e.getX();
            this.panY = e.getY();
            redraw();
        } else if (e.isPrimaryButtonDown()) {
            this.viewModel.dragged(gridX(e.getX()), gridY(e.getY()));
        }
    }

    private void mouseReleased(final MouseEvent e) {
        if (this.panning) {
            this.panning = false;
        } else if (e.getButton() == MouseButton.PRIMARY) {
            this.viewModel.released(gridX(e.getX()), gridY(e.getY()));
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
        g.setFill(this.boardColor.getValue());
        g.fillRect(0, 0, width, height);
        drawGrid(g, width, height);

        final var editor = this.viewModel.displayed();
        final var circuit = editor.circuit();
        for (final var wire : circuit.wires()) {
            drawWire(g, wire, editor.route(wire));
        }
        for (final var junction : circuit.junctions()) {
            drawVia(g, junction);
        }
        for (final var component : circuit.components()) {
            drawComponent(g, editor, component);
        }
        final var hovered = this.viewModel.hoveredEndpoint();
        hovered.flatMap(editor::position).ifPresent(point -> {
            g.setStroke(this.selectionColor.getValue());
            g.setLineWidth(2);
            final var r = 0.4 * scale();
            g.strokeOval(px(point.x()) - r, py(point.y()) - r, 2 * r, 2 * r);
        });
        drawPreview(g);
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
        if (route.size() < 2) {
            return;
        }
        final var scale = scale();
        if (this.viewModel.isSelected(wire)) {
            g.setStroke(color(this.selectionColor).deriveColor(0, 1, 1, 0.5));
            g.setLineWidth(0.6 * scale);
            g.setLineDashes();
            tracePath(g, route);
        }
        final var value = this.viewModel.value(wire.from());
        final var oscillating = this.viewModel.isOscillating(wire.from());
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
            g.setStroke(color(this.highColor).deriveColor(0, 1, 1, 0.3));
            g.setLineWidth(0.55 * scale);
            tracePath(g, route);
            g.setStroke(this.highColor.getValue());
            g.setLineWidth(0.28 * scale);
            tracePath(g, route);
        } else {
            g.setStroke(this.lowColor.getValue());
            g.setLineWidth(0.18 * scale);
            tracePath(g, route);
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
        g.setFill(valueColor(this.viewModel.value(end)));
        g.fillOval(x - r, y - r, 2 * r, 2 * r);
        g.setFill(color(this.boardColor).darker().darker());
        g.fillOval(x - r / 2.5, y - r / 2.5, r / 1.25, r / 1.25);
        if (this.viewModel.isSelected(junction.id())) {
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
                default -> throw new IllegalStateException(type.get().name());
            }
        }
        for (final var pad : footprint.pads()) {
            drawPad(g, component, pad);
        }
        if (this.viewModel.isSelected(component.id())) {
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
        for (final var pad : footprint.pads()) {
            text(g, pad.pin(), x + (pad.output() ? footprint.width() - 1.3 : 1.3), y + pad.y(), 0.6,
                    this.markingColor, pad.output() ? TextAlignment.RIGHT : TextAlignment.LEFT, false);
        }
        text(g, name, x + footprint.width() / 2.0, y + footprint.height() / 2.0, 0.7, this.markingColor,
                TextAlignment.CENTER, true);
        designator(g, component, x + 1, y - 0.15);
    }

    private void drawSwitch(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var on = this.viewModel.value(new Endpoint.PinEnd(component.id(), "Y")) == Logic.ONE;
        lead(g, x + 3, y + 1, x + 4, y + 1);
        drawBody(g, x, y + 0.2, 3, 1.6);
        g.setFill(this.leadColor.getValue());
        g.fillRoundRect(px(x + (on ? 1.6 : 0.3)), py(y + 0.5), 1.1 * scale(), scale(), 0.2 * scale(),
                0.2 * scale());
        designator(g, component, x, y - 0.15);
    }

    private void drawButton(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var on = this.viewModel.value(new Endpoint.PinEnd(component.id(), "Y")) == Logic.ONE;
        lead(g, x + 3, y + 1, x + 4, y + 1);
        g.setFill(this.leadColor.getValue());
        g.fillRect(px(x + 0.2), py(y), 2.6 * scale(), 2 * scale());
        final var r = 0.75 * scale();
        g.setFill(on ? color(this.chipColor).brighter() : this.chipColor.getValue());
        g.fillOval(px(x + 1.5) - r, py(y + 1) - r, 2 * r, 2 * r);
        designator(g, component, x, y - 0.15);
    }

    private void drawClock(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        lead(g, x + 4, y + 2, x + 5, y + 2);
        g.setFill(this.leadColor.getValue());
        g.fillRoundRect(px(x), py(y), 4 * scale(), 4 * scale(), 0.6 * scale(), 0.6 * scale());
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

    private void drawLed(final GraphicsContext g, final Component component) {
        final var x = component.x();
        final var y = component.y();
        final var on = this.viewModel.value(new Endpoint.PinEnd(component.id(), "A")) == Logic.ONE;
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
        designator(g, component, x + 1, y - 0.3);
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

    private boolean segmentOn(final Component component, final String pin) {
        return this.viewModel.value(new Endpoint.PinEnd(component.id(), pin)) == Logic.ONE;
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
        g.setFill(this.goldColor.getValue());
        g.fillRect(px(pinX) - size / 3, py(y + 1) - size / 3, size / 1.5, size / 1.5);
        text(g, component.property("name").orElse(component.id()), input ? x + 1.9 : x + 2.1, y + 1, 0.8,
                this.silkscreenColor, input ? TextAlignment.RIGHT : TextAlignment.LEFT, true);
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
        g.setStroke(this.leadColor.getValue());
        g.setLineCap(StrokeLineCap.BUTT);
        g.setLineWidth(0.3 * scale());
        g.strokeLine(px(x1), py(y1), px(x2), py(y2));
    }

    private void drawBody(final GraphicsContext g, final double x, final double y, final double width,
            final double height) {
        final var scale = scale();
        g.setFill(this.chipColor.getValue());
        g.fillRoundRect(px(x), py(y), width * scale, height * scale, 0.3 * scale, 0.3 * scale);
        g.setStroke(color(this.chipColor).brighter().brighter());
        g.setLineWidth(1);
        g.strokeLine(px(x) + 1, py(y) + 1, px(x + width) - 1, py(y) + 1);
    }

    private void drawPad(final GraphicsContext g, final Component component, final Footprint.Pad pad) {
        final var x = px(component.x() + pad.x());
        final var y = py(component.y() + pad.y());
        final var size = 0.42 * scale();
        g.setFill(this.leadColor.getValue());
        g.fillRoundRect(x - size / 2, y - size / 2, size, size, size / 3, size / 3);
        if (!pad.output() && this.viewModel.isOpenInput(component.id(), pad.pin())) {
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

    private void drawPreview(final GraphicsContext g) {
        final var preview = this.viewModel.wirePreview();
        if (preview.size() >= 2) {
            g.setStroke(this.selectionColor.getValue());
            g.setLineWidth(0.18 * scale());
            g.setLineDashes(0.5 * scale(), 0.35 * scale());
            tracePath(g, preview);
            g.setLineDashes();
        }
        this.viewModel.rubberBand().ifPresent(band -> {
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
        g.setFont(Font.font("System", bold ? FontWeight.BOLD : FontWeight.NORMAL, size * scale()));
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
