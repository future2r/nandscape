package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.stream.IntStream;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyLongWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.nandscape.compile.Compilation;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Recorder;
import name.ulbricht.nandscape.sim.Simulation;

/// The state of the logic analyzer: one row per probe of the running simulation plus one row per group of probes,
/// the span of time shown, the cursor and the trigger. Time is counted in ticks of the simulation; the view passes
/// its width in pixels and draws what this model computes.
public final class AnalyzerViewModel {

    /// The fewest ticks a pixel can show: 20 pixels per tick.
    static final double MIN_TICKS_PER_PIXEL = 0.05;
    /// The most ticks a pixel can show: a tenth of a second.
    static final double MAX_TICKS_PER_PIXEL = 1e8;
    private static final double DEFAULT_TICKS_PER_PIXEL = 1e6;
    private static final double ZOOM_FACTOR = 2;
    private static final long NANOSECONDS_PER_MICROSECOND = 1_000;
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000;

    private final BooleanProperty visible = new SimpleBooleanProperty(this, "visible");
    private final IntegerProperty capacity =
            new SimpleIntegerProperty(this, "capacity", Settings.DEFAULT_ANALYZER_CAPACITY);
    private final ObservableList<Row> rows = FXCollections.observableArrayList();
    private final ObservableList<String> triggerChoices = FXCollections.observableArrayList();
    private final ObjectProperty<String> triggerProbe = new SimpleObjectProperty<>(this, "triggerProbe");
    private final ObjectProperty<Logic> triggerValue = new SimpleObjectProperty<>(this, "triggerValue", Logic.ONE);
    private final ReadOnlyBooleanWrapper armed = new ReadOnlyBooleanWrapper(this, "armed");
    private final ReadOnlyBooleanWrapper following = new ReadOnlyBooleanWrapper(this, "following", true);
    private final ReadOnlyLongWrapper revision = new ReadOnlyLongWrapper(this, "revision");

    private Optional<Simulation> simulation = Optional.empty();
    private Optional<Recorder> recorder = Optional.empty();
    private List<String> probeLabels = List.of();
    private List<Compilation.Probe> probes = List.of();
    private double ticksPerPixel = DEFAULT_TICKS_PER_PIXEL;
    /// The time at the right edge while the view does not follow the simulation.
    private long end;
    private OptionalLong cursor = OptionalLong.empty();

    /// Creates the analyzer without a simulation.
    public AnalyzerViewModel() {
        this.capacity.subscribe(this::restartRecording);
        this.triggerProbe.subscribe(this::disarm);
        this.triggerValue.subscribe(this::disarm);
    }

    // ---- observable state ----

    /// Whether the analyzer panel is shown.
    ///
    /// @return the property
    public BooleanProperty visibleProperty() {
        return this.visible;
    }

    /// The number of changes kept per probe, one of [Settings#ANALYZER_CAPACITIES]; a change restarts recording.
    ///
    /// @return the property
    public IntegerProperty capacityProperty() {
        return this.capacity;
    }

    /// The rows, top to bottom.
    ///
    /// @return the unmodifiable list
    public ObservableList<Row> rows() {
        return FXCollections.unmodifiableObservableList(this.rows);
    }

    /// The probes the trigger can watch, by label.
    ///
    /// @return the unmodifiable list
    public ObservableList<String> triggerChoices() {
        return FXCollections.unmodifiableObservableList(this.triggerChoices);
    }

    /// The probe the trigger watches.
    ///
    /// @return the property
    public ObjectProperty<String> triggerProbeProperty() {
        return this.triggerProbe;
    }

    /// The value the trigger waits for.
    ///
    /// @return the property
    public ObjectProperty<Logic> triggerValueProperty() {
        return this.triggerValue;
    }

    /// Whether the trigger waits for its change.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty armedProperty() {
        return this.armed.getReadOnlyProperty();
    }

    /// Whether the right edge follows the time of the simulation.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty followingProperty() {
        return this.following.getReadOnlyProperty();
    }

    /// Counts the changes that need the analyzer to be drawn again.
    ///
    /// @return the observable counter
    public ReadOnlyLongProperty revisionProperty() {
        return this.revision.getReadOnlyProperty();
    }

    // ---- simulation ----

    /// Starts recording a new simulation; called before it runs. Rows, cursor and trigger are reset.
    ///
    /// @param newCompilation the compiled project with its probes, or empty if it does not compile
    /// @param newSimulation  its simulation, or empty
    public void attach(final Optional<Compilation> newCompilation, final Optional<Simulation> newSimulation) {
        stopRecording();
        this.simulation = newSimulation;
        this.probes = newCompilation.map(Compilation::probes).orElse(List.of());
        final var labels = labels(this.probes);
        this.probeLabels = List.copyOf(labels);
        this.rows.setAll(createRows());
        if (!this.triggerChoices.equals(labels)) {
            this.triggerChoices.setAll(labels);
        }
        if (!labels.contains(this.triggerProbe.get())) {
            this.triggerProbe.set(labels.isEmpty() ? null : labels.getFirst());
        }
        this.cursor = OptionalLong.empty();
        restartRecording();
    }

    /// Returns the names of the probes, each with the path of its instance.
    private static List<String> labels(final List<Compilation.Probe> probes) {
        final var labels = new ArrayList<String>();
        for (final var probe : probes) {
            final var label = label(probe.instance(), probe.name());
            if (labels.contains(label)) {
                // two probes with the same name, from a file that was not edited here: the id tells them apart
                final var id = probe.path().substring(probe.path().lastIndexOf('/') + 1);
                labels.add(label(probe.instance(), probe.name() + " (" + id + ")"));
            } else {
                labels.add(label);
            }
        }
        return labels;
    }

    /// Returns a row per probe, and below the last probe of each group the row with the number of the group.
    private List<Row> createRows() {
        final var result = new ArrayList<Row>();
        final var groups = new LinkedHashMap<String, List<Integer>>();
        for (var index = 0; index < this.probes.size(); index++) {
            final var probe = this.probes.get(index);
            result.add(new Row(this.probeLabels.get(index), List.of(index), false));
            if (!probe.group().isEmpty()) {
                groups.computeIfAbsent(label(probe.instance(), probe.group()), _ -> new ArrayList<>()).add(index);
            }
        }
        groups.forEach((label, members) -> {
            final var lastMember = members.getLast();
            var position = 0;
            while (position < result.size() && result.get(position).tracks().getFirst() != lastMember) {
                position++;
            }
            final var fromBitZero = members.stream().sorted(Comparator.comparingInt(this::bit)).toList();
            result.add(position + 1, new Row(label, fromBitZero, true));
        });
        return result;
    }

    /// Takes over what the simulation did since the last frame; the board calls this once per frame.
    public void frame() {
        this.armed.set(this.recorder.map(Recorder::isArmed).orElse(false));
        changed();
    }

    /// Arms the trigger: the next change of the chosen probe to the chosen value is marked and shown in the
    /// middle; the time before it stays visible.
    public void arm() {
        final var track = this.probeLabels.indexOf(this.triggerProbe.get());
        if (this.recorder.isEmpty() || track < 0) {
            return;
        }
        this.recorder.get().arm(track, this.triggerValue.get());
        this.armed.set(true);
        follow();
    }

    /// Disarms the trigger and forgets its mark.
    public void disarm() {
        this.recorder.ifPresent(Recorder::disarm);
        this.armed.set(false);
        changed();
    }

    /// Returns when the trigger fired.
    ///
    /// @return the time of the marked change, or empty
    public OptionalLong triggerTime() {
        return this.recorder.map(Recorder::triggerTime).orElse(OptionalLong.empty());
    }

    // ---- view ----

    /// Returns how many ticks a pixel shows.
    ///
    /// @return ticks per pixel, between [#MIN_TICKS_PER_PIXEL] and [#MAX_TICKS_PER_PIXEL]
    public double ticksPerPixel() {
        return this.ticksPerPixel;
    }

    /// Returns the time at the right edge.
    ///
    /// @param width the width of the traces in pixels
    /// @return the time of the simulation while following, the time that centers the trigger mark once it fired,
    ///         or else the time the user scrolled to
    public long end(final double width) {
        final var trigger = triggerTime();
        if (trigger.isPresent() && this.following.get()) {
            return trigger.getAsLong() + Math.round(width / 2 * this.ticksPerPixel);
        }
        return this.following.get() ? this.simulation.map(Simulation::time).orElse(0L) : this.end;
    }

    /// Shows more detail: half as many ticks per pixel.
    ///
    /// @param width the width of the traces in pixels
    /// @param x     the pixel that keeps its time, from the left edge of the traces
    public void zoomIn(final double width, final double x) {
        zoom(width, x, 1 / ZOOM_FACTOR);
    }

    /// Shows a longer span: twice as many ticks per pixel.
    ///
    /// @param width the width of the traces in pixels
    /// @param x     the pixel that keeps its time, from the left edge of the traces
    public void zoomOut(final double width, final double x) {
        zoom(width, x, ZOOM_FACTOR);
    }

    private void zoom(final double width, final double x, final double factor) {
        final var newTicksPerPixel = Math.clamp(this.ticksPerPixel * factor, MIN_TICKS_PER_PIXEL, MAX_TICKS_PER_PIXEL);
        if (!this.following.get()) {
            // the time under x stays where it is
            final var time = this.end - (width - x) * this.ticksPerPixel;
            this.end = Math.round(time + (width - x) * newTicksPerPixel);
        }
        this.ticksPerPixel = newTicksPerPixel;
        changed();
    }

    /// Moves the span of time shown; the view stops following the simulation.
    ///
    /// @param width  the width of the traces in pixels
    /// @param pixels how far, positive towards later times
    public void scroll(final double width, final double pixels) {
        final var current = end(width);
        final var latest = this.simulation.map(Simulation::time).orElse(0L);
        this.end = Math.min(latest, Math.max(0, current + Math.round(pixels * this.ticksPerPixel)));
        this.following.set(false);
        changed();
    }

    /// Lets the right edge follow the simulation again.
    public void follow() {
        this.following.set(true);
        changed();
    }

    /// Returns the time under the cursor.
    ///
    /// @return the time, or empty if no cursor is set
    public OptionalLong cursor() {
        return this.cursor;
    }

    /// Sets the cursor; the view stops following so that the cursor stays where it was placed.
    ///
    /// @param width the width of the traces in pixels
    /// @param x     the pixel, from the left edge of the traces
    public void setCursor(final double width, final double x) {
        final var right = end(width);
        this.end = right;
        this.following.set(false);
        this.cursor = OptionalLong.of(Math.max(0, Math.round(right - (width - x) * this.ticksPerPixel)));
        changed();
    }

    /// Removes the cursor.
    public void clearCursor() {
        this.cursor = OptionalLong.empty();
        changed();
    }

    /// Returns the value of a row at a point in time.
    ///
    /// @param row  the row
    /// @param tick the point in time
    /// @return `0`, `1` or `X` for a probe, the number or `X` for a group
    public String valueText(final Row row, final long tick) {
        if (this.recorder.isEmpty()) {
            return "";
        }
        return row.group() ? number(row, tick)
                : String.valueOf(this.recorder.get().value(row.tracks().getFirst(), tick).symbol());
    }

    /// Returns from when on all probes are known: the start of recording, or later once the oldest changes were
    /// dropped.
    ///
    /// @return the earliest time the traces show
    public long recordingStart() {
        return this.recorder.map(r -> IntStream.range(0, r.size()).mapToLong(r::start).max()
                .orElse(0)).orElse(0L);
    }

    /// Returns the changes of a probe row in a span of time.
    ///
    /// @param row  a row that is not a group
    /// @param from the start of the span
    /// @param to   the end of the span
    /// @param resolution the shortest time between two entries, usually the ticks of a pixel; closer changes are
    ///                   merged into a busy one
    /// @return the value at `from`, then each change up to `to`
    public List<Recorder.Change> changes(final Row row, final long from, final long to, final long resolution) {
        return this.recorder.map(r -> r.changes(row.tracks().getFirst(), from, to, resolution)).orElse(List.of());
    }

    /// Returns the values of a group row in a span of time.
    ///
    /// @param row  a group row
    /// @param from the start of the span
    /// @param to   the end of the span
    /// @param resolution the shortest time between two entries, usually the ticks of a pixel; shorter stretches are
    ///                   merged into a busy one
    /// @return the number at `from`, then each time the number changes up to `to`
    public List<Stretch> stretches(final Row row, final long from, final long to, final long resolution) {
        if (this.recorder.isEmpty()) {
            return List.of();
        }
        final var times = changeTimes(row, from, to, resolution);
        final var result = new ArrayList<Stretch>();
        times.forEach((tick, changesOften) -> {
            final var next = Optional.ofNullable(times.higherKey(tick)).orElse(Long.MAX_VALUE);
            if (changesOften || next - tick < resolution) {
                addBusy(result, tick);
                // a burst lasts less than the resolution; then the number is steady until the next change
                final var calm = tick + resolution;
                if (next >= calm && calm <= to) {
                    result.add(new Stretch(calm, number(row, calm), false));
                }
            } else {
                addSteady(result, tick, number(row, tick));
            }
        });
        return result;
    }

    /// Returns the times at which a probe of a group changes, and whether it changes often there.
    private NavigableMap<Long, Boolean> changeTimes(final Row row, final long from, final long to,
            final long resolution) {
        final var times = new TreeMap<Long, Boolean>();
        times.put(from, false);
        for (final var track : row.tracks()) {
            this.recorder.orElseThrow().changes(track, from, to, resolution)
                    .forEach(change -> times.merge(change.tick(), change.busy(), Boolean::logicalOr));
        }
        return times;
    }

    /// Adds a busy stretch, unless the last one is busy already.
    private static void addBusy(final List<Stretch> stretches, final long tick) {
        if (stretches.isEmpty() || !stretches.getLast().busy()) {
            stretches.add(new Stretch(tick, "", true));
        }
    }

    /// Adds a stretch with a number, unless the last one shows the same number.
    private static void addSteady(final List<Stretch> stretches, final long tick, final String text) {
        if (stretches.isEmpty() || stretches.getLast().busy() || !stretches.getLast().text().equals(text)) {
            stretches.add(new Stretch(tick, text, false));
        }
    }

    private String number(final Row row, final long tick) {
        var number = 0L;
        for (final var track : row.tracks()) {
            final var value = this.recorder.orElseThrow().value(track, tick);
            if (value == Logic.UNKNOWN) {
                return "X";
            }
            if (value == Logic.ONE) {
                number |= 1L << bit(track);
            }
        }
        return String.valueOf(number);
    }

    private int bit(final int track) {
        return this.probes.get(track).bit();
    }

    /// Formats a point or span of time for the axis and the cursor.
    ///
    /// @param ticks the time in ticks, which are nanoseconds
    /// @return the time with a unit from ns to s, for example `250 ns`, `1.5 ms` or `2 s`
    public static String formatTime(final long ticks) {
        final var magnitude = Math.abs(ticks);
        if (magnitude < NANOSECONDS_PER_MICROSECOND) {
            return ticks + " ns";
        }
        if (magnitude < NANOSECONDS_PER_MILLISECOND) {
            return trim(ticks / (double) NANOSECONDS_PER_MICROSECOND) + " µs";
        }
        if (magnitude < Simulation.TICKS_PER_SECOND) {
            return trim(ticks / (double) NANOSECONDS_PER_MILLISECOND) + " ms";
        }
        return trim(ticks / (double) Simulation.TICKS_PER_SECOND) + " s";
    }

    private static String trim(final double value) {
        final var text = String.format(Locale.ROOT, "%.3f", value);
        return text.replaceAll("\\.?0+$", "");
    }

    private static String label(final String instance, final String name) {
        return instance.isEmpty() ? name : instance + "/" + name;
    }

    private void restartRecording() {
        stopRecording();
        final var nets = this.probes.stream().map(Compilation.Probe::net).toList();
        this.recorder = this.simulation.map(s -> new Recorder(s, nets, this.capacity.get()));
        this.armed.set(false);
        changed();
    }

    private void stopRecording() {
        this.recorder.ifPresent(r -> this.simulation.ifPresent(s -> s.removeListener(r)));
        this.recorder = Optional.empty();
    }

    private void changed() {
        this.revision.set(this.revision.get() + 1);
    }

    /// A row of the analyzer.
    ///
    /// @param label  the name shown at the left, with the path of its instance
    /// @param tracks the probes it shows, by index; for a group sorted from bit 0 up
    /// @param group  whether it shows the number of a group
    public record Row(String label, List<Integer> tracks, boolean group) {

        /// Copies the list.
        public Row {
            tracks = List.copyOf(tracks);
        }
    }

    /// A span in which a group keeps its number.
    ///
    /// @param tick the time it begins
    /// @param text the number, or `X`; empty if busy
    /// @param busy whether the number changes more often than can be shown, up to the next stretch
    public record Stretch(long tick, String text, boolean busy) {
    }
}
