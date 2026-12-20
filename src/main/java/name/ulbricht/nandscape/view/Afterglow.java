package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import name.ulbricht.nandscape.compile.Compilation;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Net;
import name.ulbricht.nandscape.sim.Simulation;

/// Lets the dots of the dot matrix displays glow on after they are switched off, as the eye sees a multiplexed
/// display. Afterglow counts in wall-clock time: a dot is lit in a frame if it is lit at the end of the frame or was
/// lit for at least [#MIN_LIT_TICKS] at some moment of the simulation time of the frame, and it glows for
/// [#GLOW_NANOS] more. In real time a fast row scan therefore gives a steady picture without the glitches of a few
/// nanoseconds, while in slow motion the single rows and the glitches can be seen while they last.
final class Afterglow implements Simulation.Listener {

    /// How long a dot glows on after it was lit, in nanoseconds of wall-clock time.
    static final long GLOW_NANOS = 20_000_000;

    /// How long a dot must have been lit between two frames to glow, in ticks of simulation time.
    static final long MIN_LIT_TICKS = 1000;

    /// The state of one display; the arrays are indexed by row × columns + column.
    private static final class Display {

        private final Compilation.Matrix matrix;
        private final boolean[] litNow;
        /// The tick at which a lit dot was switched on.
        private final long[] litSince;
        /// Whether a dot was lit long enough since the last frame.
        private final boolean[] litSinceFrame;
        /// The wall-clock time of the last frame in which a dot was lit.
        private final long[] lastLit;

        Display(final Compilation.Matrix matrix) {
            this.matrix = matrix;
            final var dots = matrix.rows().size() * matrix.columns().size();
            this.litNow = new boolean[dots];
            this.litSince = new long[dots];
            this.litSinceFrame = new boolean[dots];
            this.lastLit = new long[dots];
            Arrays.fill(this.lastLit, Long.MIN_VALUE);
        }
    }

    private final Simulation simulation;
    private final Map<String, Display> displays = new HashMap<>();
    /// The displays that have a row or column on a net, by net index.
    private final Map<Integer, List<Display>> byNet = new HashMap<>();

    /// Starts watching the displays of a compiled circuit.
    ///
    /// @param compilation the compiled circuit
    /// @param simulation  its simulation
    Afterglow(final Compilation compilation, final Simulation simulation) {
        this.simulation = simulation;
        for (final var matrix : compilation.matrices()) {
            final var display = new Display(matrix);
            this.displays.put(matrix.path(), display);
            for (final var net : matrix.rows()) {
                register(net, display);
            }
            for (final var net : matrix.columns()) {
                register(net, display);
            }
            update(display, simulation.time());
        }
        if (!this.displays.isEmpty()) {
            simulation.addListener(this);
        }
    }

    private void register(final Net net, final Display display) {
        final var list = this.byNet.computeIfAbsent(net.index(), _ -> new ArrayList<>());
        if (!list.contains(display)) {
            list.add(display);
        }
    }

    /// Stops watching the simulation.
    void detach() {
        this.simulation.removeListener(this);
    }

    @Override
    public void changed(final Net net, final long tick, final Logic value) {
        for (final var display : this.byNet.getOrDefault(net.index(), List.of())) {
            update(display, tick);
        }
    }

    private void update(final Display display, final long tick) {
        final var columns = display.matrix.columns().size();
        for (var row = 0; row < display.matrix.rows().size(); row++) {
            for (var column = 0; column < columns; column++) {
                final var dot = row * columns + column;
                final var lit = lit(display, row, column);
                if (lit && !display.litNow[dot]) {
                    display.litSince[dot] = tick;
                } else if (!lit && display.litNow[dot] && tick - display.litSince[dot] >= MIN_LIT_TICKS) {
                    display.litSinceFrame[dot] = true;
                }
                display.litNow[dot] = lit;
            }
        }
    }

    private boolean lit(final Display display, final int row, final int column) {
        return this.simulation.value(display.matrix.rows().get(row)) == Logic.ONE
                && this.simulation.value(display.matrix.columns().get(column)) == Logic.ONE;
    }

    /// Ends a frame: every dot that is lit now or was lit long enough since the last frame starts to glow on from
    /// now.
    ///
    /// @param nanoTime the wall-clock time in nanoseconds
    void frame(final long nanoTime) {
        for (final var display : this.displays.values()) {
            for (var dot = 0; dot < display.litNow.length; dot++) {
                if (display.litNow[dot] || display.litSinceFrame[dot]) {
                    display.lastLit[dot] = nanoTime;
                    display.litSinceFrame[dot] = false;
                }
            }
        }
    }

    /// Tells whether a dot is lit or still glows.
    ///
    /// @param path     the hierarchical path of the display
    /// @param row      the row, 0 at the top
    /// @param column   the column, 0 at the right (`C0`)
    /// @param nanoTime the wall-clock time in nanoseconds
    /// @return `true` if the dot is lit now or was lit less than [#GLOW_NANOS] ago
    boolean glows(final String path, final int row, final int column, final long nanoTime) {
        final var display = this.displays.get(path);
        if (display == null || row < 0 || column < 0 || row >= display.matrix.rows().size()
                || column >= display.matrix.columns().size()) {
            return false;
        }
        final var dot = row * display.matrix.columns().size() + column;
        final var last = display.lastLit[dot];
        return display.litNow[dot] || last != Long.MIN_VALUE && nanoTime - last < GLOW_NANOS;
    }

    /// Tells whether a dot that is not lit any more still glows, so that the board has to be drawn again.
    ///
    /// @param nanoTime the wall-clock time in nanoseconds
    /// @return `true` if some dot glows on
    boolean isFading(final long nanoTime) {
        return this.displays.values().stream().flatMapToLong(display -> Arrays.stream(display.lastLit))
                .anyMatch(last -> last != Long.MIN_VALUE && nanoTime - last < GLOW_NANOS);
    }
}
