package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javafx.animation.AnimationTimer;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.beans.property.ReadOnlyDoubleWrapper;
import javafx.css.CssMetaData;
import javafx.css.Styleable;
import javafx.css.StyleableProperty;
import javafx.css.StyleablePropertyFactory;
import javafx.geometry.Orientation;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.ScrollBar;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Project;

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
    /// The zoom factors that Ctrl++ and Ctrl+- step through, from [#MIN_ZOOM] to [#MAX_ZOOM].
    private static final List<Double> ZOOM_STEPS = List.of(MIN_ZOOM, 0.75, 1.0, 1.5, 2.0, 3.0, 4.0, MAX_ZOOM);
    /// How close a zoom factor must be to a step to count as that step.
    private static final double ZOOM_EPSILON = 0.001;
    /// The margin around the board when it is fitted into the window, in grid units.
    private static final double FIT_MARGIN = 1;
    private static final double GLYPH_MARGIN = 0.5;
    private static final String GLYPH = "#glyph";
    private static final StyleablePropertyFactory<BoardView> STYLES =
            new StyleablePropertyFactory<>(Region.getClassCssMetaData());

    private final Map<BoardColor, StyleableProperty<Color>> colors = new EnumMap<>(BoardColor.class);
    private final BoardViewModel viewModel;
    private final Canvas canvas = new Canvas();
    private final ScrollBar horizontalBar = new ScrollBar();
    private final ScrollBar verticalBar = new ScrollBar();
    /// Where the scrolled area begins, in pixels of the canvas, as the scroll bars were last set.
    private double scrollLeft;
    private double scrollTop;
    /// Set while the scroll bars are set from the drawing, so that this is not taken as scrolling.
    private boolean updatingBars;
    /// Whether this is a picture of a single component in the palette rather than the board.
    private final boolean glyph;
    private final ReadOnlyDoubleWrapper zoom = new ReadOnlyDoubleWrapper(this, "zoom", DEFAULT_ZOOM);
    private double offsetX = GRID * DEFAULT_ZOOM;
    private double offsetY = GRID * DEFAULT_ZOOM;
    private boolean spaceDown;
    /// Whether [#fit()] was called before the board had a size.
    private boolean fitPending;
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
        // the mouse edits on the drawing only, not on the scroll bars
        this.canvas.addEventHandler(MouseEvent.MOUSE_PRESSED, this::mousePressed);
        this.canvas.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::mouseDragged);
        this.canvas.addEventHandler(MouseEvent.MOUSE_RELEASED, this::mouseReleased);
        this.canvas.addEventHandler(MouseEvent.MOUSE_MOVED,
                e -> viewModel.moved(modelX(e.getX()), modelY(e.getY())));
        this.horizontalBar.setOrientation(Orientation.HORIZONTAL);
        this.verticalBar.setOrientation(Orientation.VERTICAL);
        for (final var bar : List.of(this.horizontalBar, this.verticalBar)) {
            bar.setFocusTraversable(false);
            bar.valueProperty().subscribe(this::scrolledBy);
            // the range follows the board again once the mouse lets go of the bar
            bar.pressedProperty().subscribe(pressed -> {
                if (!pressed) {
                    redraw();
                }
            });
            getChildren().add(bar);
        }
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
        for (final var color : BoardColor.values()) {
            this.colors.put(color, STYLES.createStyleableColorProperty(this, color.property(), color.property(),
                    view -> view.colors.get(color), color.initialValue()));
        }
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
        return this.zoom.get();
    }

    /// Returns the zoom factor as a property, 1 for 100 %.
    ///
    /// @return the zoom factor
    public ReadOnlyDoubleProperty zoomProperty() {
        return this.zoom.getReadOnlyProperty();
    }

    /// Zooms in to the next step (Ctrl++), around the middle of the visible area.
    public void zoomIn() {
        for (final var step : ZOOM_STEPS) {
            if (step > this.zoom.get() + ZOOM_EPSILON) {
                zoomTo(step);
                return;
            }
        }
    }

    /// Zooms out to the previous step (Ctrl+-), around the middle of the visible area.
    public void zoomOut() {
        for (var index = ZOOM_STEPS.size() - 1; index >= 0; index--) {
            if (ZOOM_STEPS.get(index) < this.zoom.get() - ZOOM_EPSILON) {
                zoomTo(ZOOM_STEPS.get(index));
                return;
            }
        }
    }

    /// Shows the board at 100 % (Ctrl+1), one grid unit being 10 px, around the middle of the visible area.
    public void actualSize() {
        zoomTo(1);
    }

    /// Sets the scroll bars to the board and its margin, or to the visible area where that reaches further. While a
    /// thumb is dragged, its range stays as it was, so that the thumb does not run away from the mouse.
    private void updateScrollBars(final Area board) {
        final var projection = projection();
        final var area = board.grownBy(FIT_MARGIN);
        this.updatingBars = true;
        try {
            this.scrollLeft = setScrollBar(this.horizontalBar, projection.x(area.left()),
                    projection.x(area.right()), this.canvas.getWidth(), this.scrollLeft);
            this.scrollTop = setScrollBar(this.verticalBar, projection.y(area.top()),
                    projection.y(area.bottom()), this.canvas.getHeight(), this.scrollTop);
        } finally {
            this.updatingBars = false;
        }
    }

    /// Sets a scroll bar to content from `start` to `end`, in pixels of the canvas, of which `0` to `visible` is
    /// shown.
    ///
    /// @return where the scrolled area begins, in pixels of the canvas
    private static double setScrollBar(final ScrollBar bar, final double start, final double end,
            final double visible, final double previous) {
        if (bar.isPressed()) {
            return previous;
        }
        final var from = Math.min(start, 0);
        final var to = Math.max(end, visible);
        final var max = Math.max(0, to - from - visible);
        bar.setMin(0);
        bar.setMax(max);
        // the thumb takes the share of the content that is visible
        bar.setVisibleAmount(max <= 0 ? 1 : max * visible / (to - from));
        bar.setUnitIncrement(GRID * 2);
        bar.setBlockIncrement(visible * 0.9);
        bar.setValue(-from);
        bar.setDisable(max <= 0);
        return from;
    }

    /// Moves the board when a scroll bar is moved by the user.
    private void scrolledBy() {
        if (this.updatingBars) {
            return;
        }
        final var left = -this.horizontalBar.getValue();
        final var top = -this.verticalBar.getValue();
        this.offsetX += left - this.scrollLeft;
        this.offsetY += top - this.scrollTop;
        this.scrollLeft = left;
        this.scrollTop = top;
        redraw();
    }

    private void zoomTo(final double newZoom) {
        zoomAround(this.canvas.getWidth() / 2, this.canvas.getHeight() / 2, newZoom);
    }

    /// Sets the zoom and keeps the point at a pixel of the canvas where it is.
    private void zoomAround(final double x, final double y, final double newZoom) {
        final var before = projection();
        this.zoom.set(newZoom);
        this.offsetX = x - before.column(x) * GRID * newZoom;
        this.offsetY = y - before.row(y) * GRID * newZoom;
        redraw();
    }

    /// Fits the board into the visible area (Ctrl+0); a picture in the palette fits its component.
    public void fit() {
        if (!this.glyph && (this.canvas.getWidth() <= 0 || this.canvas.getHeight() <= 0)) {
            // not laid out yet: fitted as soon as it has a size
            this.fitPending = true;
            return;
        }
        final var area = this.glyph ? glyphArea() : boardArea();
        final var width = Math.max(1, this.canvas.getWidth());
        final var height = Math.max(1, this.canvas.getHeight());
        final var fitting = Math.min(width / (area.width() * GRID), height / (area.height() * GRID));
        this.zoom.set(this.glyph ? fitting : Math.clamp(fitting, MIN_ZOOM, MAX_ZOOM));
        final var scale = GRID * this.zoom.get();
        this.offsetX = (width - (area.right() + area.left()) * scale) / 2;
        this.offsetY = (height - (area.bottom() + area.top()) * scale) / 2;
        redraw();
    }

    private Area boardArea() {
        final var layout = BoardLayout.of(this.viewModel);
        return layout.bounds(layout.routes()).grownBy(FIT_MARGIN);
    }

    private Area glyphArea() {
        final var editor = this.viewModel.editor();
        var area = Area.EMPTY;
        for (final var component : editor.circuit().components()) {
            final var footprint = editor.footprint(component);
            area = area.with(component.x(), component.y(), component.x() + footprint.width(),
                    component.y() + footprint.height());
        }
        return area.grownBy(GLYPH_MARGIN);
    }

    // the board takes the space it gets: its drawing and scroll bars follow its size, so they must not make it grow
    @Override
    protected double computePrefWidth(final double height) {
        return this.glyph ? super.computePrefWidth(height) : 0;
    }

    @Override
    protected double computePrefHeight(final double width) {
        return this.glyph ? super.computePrefHeight(width) : 0;
    }

    @Override
    protected double computeMinWidth(final double height) {
        return this.glyph ? super.computeMinWidth(height) : 0;
    }

    @Override
    protected double computeMinHeight(final double width) {
        return this.glyph ? super.computeMinHeight(width) : 0;
    }

    @Override
    protected void layoutChildren() {
        if (this.glyph) {
            this.canvas.setWidth(getWidth());
            this.canvas.setHeight(getHeight());
        } else {
            final var barHeight = this.horizontalBar.prefHeight(-1);
            final var barWidth = this.verticalBar.prefWidth(-1);
            final var width = Math.max(0, getWidth() - barWidth);
            final var height = Math.max(0, getHeight() - barHeight);
            this.canvas.setWidth(width);
            this.canvas.setHeight(height);
            this.horizontalBar.resizeRelocate(0, height, width, barHeight);
            this.verticalBar.resizeRelocate(width, 0, barWidth, height);
        }
        if (this.glyph || this.fitPending && this.canvas.getWidth() > 0 && this.canvas.getHeight() > 0) {
            this.fitPending = false;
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
            if (glassBoxPressed(e)) {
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
    private boolean glassBoxPressed(final MouseEvent e) {
        final var x = projection().column(e.getX());
        final var y = projection().row(e.getY());
        final var layout = BoardLayout.of(this.viewModel);
        final var box = layout.glassBoxAt(x, y);
        if (box.isPresent() && e.getClickCount() == 2) {
            final var chip = box.get().chip();
            final var inside = box.get().inside();
            final var origin = box.get().origin(layout.toBoard(chip.position()));
            final var inner = inside.componentAt(x - origin.x(), y - origin.y());
            if (inner.flatMap(inside::definition).isPresent()) {
                this.viewModel.openInside(chip.id(), inner.get().id());
            } else {
                this.viewModel.toggleGlassBox(chip.id());
            }
        }
        return box.isPresent();
    }

    /// Converts a mouse column to the circuit, undoing the room made for open glass boxes.
    private double modelX(final double x) {
        return BoardLayout.of(this.viewModel).toCircuitX(projection().column(x));
    }

    /// Converts a mouse row to the circuit, undoing the room made for open glass boxes.
    private double modelY(final double y) {
        return BoardLayout.of(this.viewModel).toCircuitY(projection().row(y));
    }

    private void mouseDragged(final MouseEvent e) {
        if (this.panning) {
            pan(e.getX() - this.panX, e.getY() - this.panY);
            this.panX = e.getX();
            this.panY = e.getY();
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
            zoomAround(e.getX(), e.getY(), Math.clamp(this.zoom.get() * factor, MIN_ZOOM, MAX_ZOOM));
        } else if (e.isShiftDown()) {
            pan(e.getDeltaY() + e.getDeltaX(), 0);
        } else {
            pan(e.getDeltaX(), e.getDeltaY());
        }
        e.consume();
    }

    private void pan(final double dx, final double dy) {
        this.offsetX += dx;
        this.offsetY += dy;
        redraw();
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

    private Projection projection() {
        return new Projection(this.offsetX, this.offsetY, GRID * this.zoom.get());
    }

    private void redraw() {
        final var pen = new BoardPen(this.canvas.getGraphicsContext2D(), projection(),
                color -> this.colors.get(color).getValue(), this.glyph);
        final var painter = new BoardPainter(pen, this.viewModel, Signals.of(this.viewModel, this.now));
        final var layout = BoardLayout.of(this.viewModel);
        final var routes = layout.routes();
        if (this.glyph) {
            painter.drawGlyphBackground();
        } else {
            final var board = layout.bounds(routes);
            painter.drawWorkbench();
            painter.drawBoard(board, layout.editor().circuit().name());
            updateScrollBars(board);
        }
        painter.drawCircuit(layout, routes);
        painter.drawInteraction(layout);
    }
}
