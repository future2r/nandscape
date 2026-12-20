package name.ulbricht.nandscape.view;

import java.util.List;

import javafx.css.CssMetaData;
import javafx.css.Styleable;
import javafx.css.StyleableProperty;
import javafx.css.StyleablePropertyFactory;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.sim.Logic;

/// Draws the logic analyzer: the names of the rows at the left, a trace per probe and the numbers of groups as
/// hexagonal stretches, the time axis at the bottom, the cursor and the trigger mark. The mouse wheel zooms at the
/// pointer, dragging or the wheel with Shift moves the time, a click sets the cursor and Escape removes it.
public final class AnalyzerView extends Region {

    /// The width of the column with the names.
    static final double LABEL_WIDTH = 140;
    private static final double ROW_HEIGHT = 26;
    private static final double TRACE_HEIGHT = 14;
    private static final double AXIS_HEIGHT = 22;
    private static final double TOP = 6;
    private static final double MIN_GRID_PIXELS = 90;
    private static final double SLANT = 3;
    private static final double FONT_SIZE = 11;
    private static final double SCROLL_PIXELS = 60;
    private static final double DRAG_THRESHOLD = 3;

    private static final StyleablePropertyFactory<AnalyzerView> STYLES =
            new StyleablePropertyFactory<>(Region.getClassCssMetaData());

    private final StyleableProperty<Paint> textColor =
            STYLES.createStyleablePaintProperty(this, "textColor", "-text-color", v -> v.textColor, Color.BLACK);
    private final StyleableProperty<Paint> gridColor =
            STYLES.createStyleablePaintProperty(this, "gridColor", "-grid-color", v -> v.gridColor, Color.GRAY);
    private final StyleableProperty<Paint> traceColor =
            STYLES.createStyleablePaintProperty(this, "traceColor", "-trace-color", v -> v.traceColor, Color.GREEN);
    private final StyleableProperty<Paint> unknownColor = STYLES.createStyleablePaintProperty(this,
            "unknownColor", "-unknown-color", v -> v.unknownColor, Color.RED);
    private final StyleableProperty<Paint> groupColor =
            STYLES.createStyleablePaintProperty(this, "groupColor", "-group-color", v -> v.groupColor, Color.TEAL);
    private final StyleableProperty<Paint> cursorColor = STYLES.createStyleablePaintProperty(this,
            "cursorColor", "-cursor-color", v -> v.cursorColor, Color.BLUE);
    private final StyleableProperty<Paint> triggerColor = STYLES.createStyleablePaintProperty(this,
            "triggerColor", "-trigger-color", v -> v.triggerColor, Color.ORANGE);

    private final AnalyzerViewModel viewModel;
    private final Canvas canvas = new Canvas();
    private double pressX;
    private double lastX;
    private boolean dragged;

    /// Creates the analyzer.
    ///
    /// @param viewModel the state of the analyzer
    public AnalyzerView(final AnalyzerViewModel viewModel) {
        this.viewModel = viewModel;
        getStyleClass().add("analyzer-view");
        setFocusTraversable(true);
        getChildren().add(this.canvas);
        viewModel.revisionProperty().subscribe(this::redraw);
        viewModel.rows().subscribe(this::requestLayout);
        addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            requestFocus();
            this.pressX = e.getX();
            this.lastX = e.getX();
            this.dragged = false;
        });
        addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
            if (Math.abs(e.getX() - this.pressX) > DRAG_THRESHOLD) {
                this.dragged = true;
            }
            if (this.dragged) {
                viewModel.scroll(traceWidth(), this.lastX - e.getX());
                this.lastX = e.getX();
            }
        });
        addEventHandler(MouseEvent.MOUSE_RELEASED, e -> {
            if (this.dragged || e.getX() < LABEL_WIDTH) {
                return;
            }
            if (e.getButton() == MouseButton.PRIMARY) {
                viewModel.setCursor(traceWidth(), e.getX() - LABEL_WIDTH);
            } else {
                viewModel.clearCursor();
            }
        });
        addEventHandler(ScrollEvent.SCROLL, this::scrolled);
        addEventHandler(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                viewModel.clearCursor();
                e.consume();
            }
        });
    }

    /// Shows more detail around the middle of the traces.
    public void zoomIn() {
        this.viewModel.zoomIn(traceWidth(), traceWidth() / 2);
    }

    /// Shows a longer span around the middle of the traces.
    public void zoomOut() {
        this.viewModel.zoomOut(traceWidth(), traceWidth() / 2);
    }

    @Override
    public List<CssMetaData<? extends Styleable, ?>> getCssMetaData() {
        return getClassCssMetaData();
    }

    /// Returns the CSS properties of the analyzer.
    ///
    /// @return the colors of the analyzer and those of [Region]
    public static List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
        return STYLES.getCssMetaData();
    }

    @Override
    protected double computePrefHeight(final double width) {
        return computeMinHeight(width);
    }

    @Override
    protected double computeMinHeight(final double width) {
        return TOP + Math.max(1, this.viewModel.rows().size()) * ROW_HEIGHT + TOP + AXIS_HEIGHT;
    }

    @Override
    protected void layoutChildren() {
        this.canvas.setWidth(getWidth());
        this.canvas.setHeight(getHeight());
        redraw();
    }

    private void scrolled(final ScrollEvent event) {
        final var width = traceWidth();
        final var delta = event.getDeltaY() != 0 ? event.getDeltaY() : event.getDeltaX();
        if (event.isShiftDown() || event.getDeltaX() != 0 && event.getDeltaY() == 0) {
            this.viewModel.scroll(width, delta > 0 ? -SCROLL_PIXELS : SCROLL_PIXELS);
        } else {
            final var x = Math.clamp(event.getX() - LABEL_WIDTH, 0, width);
            if (delta > 0) {
                this.viewModel.zoomIn(width, x);
            } else if (delta < 0) {
                this.viewModel.zoomOut(width, x);
            }
        }
        event.consume();
    }

    private double traceWidth() {
        return Math.max(1, getWidth() - LABEL_WIDTH);
    }

    private void redraw() {
        final var g = this.canvas.getGraphicsContext2D();
        final var width = getWidth();
        final var height = getHeight();
        g.clearRect(0, 0, width, height);
        if (width <= LABEL_WIDTH) {
            return;
        }
        g.setFont(Font.font(FONT_SIZE));
        g.setTextBaseline(VPos.CENTER);
        final var traces = traceWidth();
        final var perPixel = this.viewModel.ticksPerPixel();
        final var end = this.viewModel.end(traces);
        final var start = end - Math.round(traces * perPixel);
        // nothing is drawn before the recording
        final var from = Math.min(end, Math.max(start, this.viewModel.recordingStart()));
        final var rows = this.viewModel.rows();
        if (rows.isEmpty()) {
            g.setFill(this.textColor.getValue());
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(Messages.format("analyzer.empty"), 8, height / 2);
            return;
        }
        drawAxis(g, start, perPixel, traces, height);
        g.save();
        g.beginPath();
        g.rect(0, 0, width, height - AXIS_HEIGHT);
        g.clip();
        for (var index = 0; index < rows.size(); index++) {
            final var row = rows.get(index);
            final var bottom = TOP + (index + 1) * ROW_HEIGHT - (ROW_HEIGHT - TRACE_HEIGHT) / 2;
            g.setFill(this.textColor.getValue());
            g.setTextAlign(TextAlignment.LEFT);
            g.fillText(row.label(), 6, bottom - TRACE_HEIGHT / 2, LABEL_WIDTH - 12);
            g.save();
            g.beginPath();
            g.rect(LABEL_WIDTH, 0, traces, height);
            g.clip();
            if (row.group()) {
                drawGroup(g, row, start, from, end, perPixel, bottom);
            } else {
                drawTrace(g, row, start, from, end, perPixel, bottom);
            }
            g.restore();
        }
        g.restore();
        drawMarks(g, start, perPixel, height);
    }

    private double x(final long tick, final long start, final double perPixel) {
        return LABEL_WIDTH + (tick - start) / perPixel;
    }

    private void drawAxis(final GraphicsContext g, final long start, final double perPixel, final double traces,
            final double height) {
        final var step = gridStep(perPixel);
        g.setStroke(this.gridColor.getValue());
        g.setFill(this.textColor.getValue());
        g.setLineWidth(1);
        g.setTextAlign(TextAlignment.CENTER);
        for (var tick = Math.max(0, Math.floorDiv(start, step) * step); tick <= start + traces * perPixel;
                tick += step) {
            final var x = Math.round(x(tick, start, perPixel)) + 0.5;
            if (x < LABEL_WIDTH) {
                continue;
            }
            g.strokeLine(x, 0, x, height - AXIS_HEIGHT);
            g.fillText(AnalyzerViewModel.formatTime(tick), x, height - AXIS_HEIGHT / 2);
        }
        g.strokeLine(LABEL_WIDTH + 0.5, 0, LABEL_WIDTH + 0.5, height);
    }

    /// Returns the distance of the grid lines: 1, 2 or 5 times a power of ten ticks, at least
    /// [#MIN_GRID_PIXELS] apart.
    static long gridStep(final double perPixel) {
        final var minimum = MIN_GRID_PIXELS * perPixel;
        var power = 1L;
        while (true) {
            for (final var factor : new long[] {1, 2, 5}) {
                if (factor * power >= minimum) {
                    return factor * power;
                }
            }
            power *= 10;
        }
    }

    private void drawTrace(final GraphicsContext g, final AnalyzerViewModel.Row row, final long start,
            final long from, final long end, final double perPixel, final double bottom) {
        final var changes = this.viewModel.changes(row, from, end, resolution(perPixel));
        g.setLineWidth(2);
        for (var index = 0; index < changes.size(); index++) {
            final var change = changes.get(index);
            final var x1 = x(change.tick(), start, perPixel);
            final var x2 = index + 1 < changes.size() ? x(changes.get(index + 1).tick(), start, perPixel)
                    : x(end, start, perPixel);
            final var value = change.value();
            if (value == Logic.UNKNOWN) {
                g.setFill(color(this.unknownColor).deriveColor(0, 1, 1, 0.3));
                g.fillRect(x1, bottom - TRACE_HEIGHT, x2 - x1, TRACE_HEIGHT);
                continue;
            }
            final var y = value == Logic.ONE ? bottom - TRACE_HEIGHT : bottom;
            g.setStroke(this.traceColor.getValue());
            if (change.busy()) {
                // several changes within a pixel: a solid bar, then the level they end at
                g.setFill(this.traceColor.getValue());
                g.fillRect(x1 - 1, bottom - TRACE_HEIGHT, Math.min(x2 - x1, 1) + 1, TRACE_HEIGHT);
            }
            g.strokeLine(x1, y, x2, y);
            if (index > 0) {
                g.strokeLine(x1, bottom - TRACE_HEIGHT, x1, bottom);
            }
        }
    }

    private void drawGroup(final GraphicsContext g, final AnalyzerViewModel.Row row, final long start,
            final long from, final long end, final double perPixel, final double bottom) {
        final var stretches = this.viewModel.stretches(row, from, end, resolution(perPixel));
        final var middle = bottom - TRACE_HEIGHT / 2;
        g.setLineWidth(1.2);
        g.setTextAlign(TextAlignment.CENTER);
        for (var index = 0; index < stretches.size(); index++) {
            final var stretch = stretches.get(index);
            final var x1 = x(stretch.tick(), start, perPixel) + 1;
            final var x2 = (index + 1 < stretches.size() ? x(stretches.get(index + 1).tick(), start, perPixel)
                    : x(end, start, perPixel) + SLANT) - 1;
            if (stretch.busy()) {
                g.setFill(this.groupColor.getValue());
                g.fillRect(x1 - 1, bottom - TRACE_HEIGHT, Math.max(1, x2 - x1 + 1), TRACE_HEIGHT);
                continue;
            }
            final var slant = Math.min(SLANT, (x2 - x1) / 2);
            final var unknown = stretch.text().equals("X");
            final var color = unknown ? this.unknownColor : this.groupColor;
            g.setStroke(color.getValue());
            g.strokePolygon(new double[] {x1, x1 + slant, x2 - slant, x2, x2 - slant, x1 + slant},
                    new double[] {middle, bottom - TRACE_HEIGHT, bottom - TRACE_HEIGHT, middle, bottom, bottom}, 6);
            final var visibleLeft = Math.max(x1, LABEL_WIDTH);
            final var room = x2 - visibleLeft - 2 * slant;
            if (room > FONT_SIZE) {
                g.setFill(this.textColor.getValue());
                g.fillText(stretch.text(), visibleLeft + slant + room / 2, middle, room);
            }
        }
    }

    /// Returns the ticks of a pixel, the finest time worth drawing.
    private static long resolution(final double perPixel) {
        return Math.max(1, (long) Math.ceil(perPixel));
    }

    private void drawMarks(final GraphicsContext g, final long start, final double perPixel, final double height) {
        final var trigger = this.viewModel.triggerTime();
        g.setLineWidth(1);
        g.setLineDashes(4, 3);
        if (trigger.isPresent()) {
            final var x = x(trigger.getAsLong(), start, perPixel);
            if (x >= LABEL_WIDTH) {
                g.setStroke(this.triggerColor.getValue());
                g.strokeLine(x, 0, x, height - AXIS_HEIGHT);
            }
        }
        final var cursor = this.viewModel.cursor();
        if (cursor.isPresent()) {
            final var x = x(cursor.getAsLong(), start, perPixel);
            if (x >= LABEL_WIDTH) {
                g.setStroke(this.cursorColor.getValue());
                g.strokeLine(x, 0, x, height - AXIS_HEIGHT);
                g.setLineDashes();
                g.setFill(this.cursorColor.getValue());
                g.setTextAlign(TextAlignment.LEFT);
                g.fillText(AnalyzerViewModel.formatTime(cursor.getAsLong()), x + 4, TOP / 2 + FONT_SIZE / 2);
                final var rows = this.viewModel.rows();
                for (var index = 0; index < rows.size(); index++) {
                    final var bottom = TOP + (index + 1) * ROW_HEIGHT - (ROW_HEIGHT - TRACE_HEIGHT) / 2;
                    g.fillText(this.viewModel.valueText(rows.get(index), cursor.getAsLong()), x + 4,
                            bottom + (ROW_HEIGHT - TRACE_HEIGHT) / 4);
                }
            }
        }
        g.setLineDashes();
    }

    private static Color color(final StyleableProperty<Paint> property) {
        return property.getValue() instanceof final Color color ? color : Color.GRAY;
    }
}
