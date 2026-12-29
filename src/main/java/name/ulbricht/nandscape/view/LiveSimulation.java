package name.ulbricht.nandscape.view;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;

import name.ulbricht.nandscape.compile.Compilation;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Primitive;
import name.ulbricht.nandscape.sim.Scheduler;
import name.ulbricht.nandscape.sim.Simulation;

/// The simulation that runs alongside the board, bound to the wall clock. It is started again after every change of the
/// circuit; there is none while the circuit does not compile. Components and nets are named by their path from the main
/// circuit.
final class LiveSimulation {

    /// How long a new simulation runs right away, so that the values of the switches have arrived.
    private static final long SETTLE_TICKS = 10_000;

    /// How long a button keeps a value at least. In slow motion a click can be shorter than a latch needs to take it
    /// over, which would set the latch oscillating.
    private static final long BUTTON_TICKS = 5;

    private final LongSupplier clock;
    private final AnalyzerViewModel analyzer;
    private long ticksPerSecond = Simulation.TICKS_PER_SECOND;
    private Optional<Run> run = Optional.empty();
    /// Whether a dot still glew on at the last frame, so that the board is drawn once more when it goes dark.
    private boolean fading;
    /// The values the user gave switches and buttons, by path; they survive a restart.
    private final Map<String, Logic> sourceValues = new HashMap<>();
    /// When each button changes last, by path, in ticks of the current simulation; may still be to come.
    private final Map<String, Long> buttonChanges = new HashMap<>();

    /// Creates the state without a simulation.
    ///
    /// @param clock    the wall-clock time in nanoseconds
    /// @param analyzer the analyzer that records every simulation
    LiveSimulation(final LongSupplier clock, final AnalyzerViewModel analyzer) {
        this.clock = clock;
        this.analyzer = analyzer;
    }

    /// Starts a new simulation; switches keep their values, and it runs if the last one did.
    ///
    /// @param compilation the compiled project
    /// @param seed        the seed for the random values at power-up
    void restart(final Compilation compilation, final long seed) {
        final var wasRunning = isRunning();
        final var simulation = new Simulation(compilation.netlist(), seed);
        this.buttonChanges.clear();
        this.sourceValues.keySet().removeIf(path -> !isSource(compilation, path));
        this.sourceValues.forEach(simulation::set);
        this.analyzer.attach(Optional.of(compilation), Optional.of(simulation));
        this.run.ifPresent(last -> last.afterglow().detach());
        final var afterglow = new Afterglow(compilation, simulation);
        simulation.runUntil(simulation.time() + SETTLE_TICKS);
        final var scheduler = new Scheduler(simulation);
        scheduler.setTicksPerSecond(this.ticksPerSecond);
        if (wasRunning) {
            scheduler.start(this.clock.getAsLong());
        }
        this.run = Optional.of(new Run(compilation, simulation, scheduler, afterglow));
    }

    private static boolean isSource(final Compilation compilation, final String path) {
        return compilation.netlist().primitives().stream()
                .anyMatch(p -> p instanceof Primitive.Source && p.path().equals(path));
    }

    /// Ends the simulation without a new one.
    void stop() {
        this.analyzer.attach(Optional.empty(), Optional.empty());
        this.run.ifPresent(last -> last.afterglow().detach());
        this.run = Optional.empty();
    }

    /// Returns the simulation, or empty while the circuit does not compile.
    Optional<Simulation> simulation() {
        return this.run.map(Run::simulation);
    }

    boolean isRunning() {
        return this.run.map(current -> current.scheduler().isRunning()).orElse(false);
    }

    /// Starts or pauses the simulation.
    void toggleRunning() {
        this.run.map(Run::scheduler).ifPresent(scheduler -> {
            if (scheduler.isRunning()) {
                scheduler.pause();
            } else {
                scheduler.start(this.clock.getAsLong());
            }
        });
    }

    void setTicksPerSecond(final long newTicksPerSecond) {
        this.ticksPerSecond = newTicksPerSecond;
        this.run.ifPresent(current -> current.scheduler().setTicksPerSecond(newTicksPerSecond));
    }

    /// Advances to the next clock edge.
    ///
    /// @return `false` if the simulation has no clock
    boolean step() {
        if (this.run.isEmpty()) {
            return true;
        }
        final var stepped = this.run.get().scheduler().step(this.clock.getAsLong());
        this.run.get().afterglow().frame(this.clock.getAsLong());
        this.fading = true;
        return stepped;
    }

    /// Lets the running simulation follow the wall clock. It halts if a net oscillates.
    void followClock() {
        final var now = this.clock.getAsLong();
        this.run.ifPresent(current -> {
            current.scheduler().frame(now);
            current.afterglow().frame(now);
        });
        this.fading = true;
    }

    /// Lets the dots that glow on go dark while the simulation is paused.
    ///
    /// @return `true` if the board has to be drawn: while dots glow, and once more after the last one
    boolean fade() {
        final var now = this.clock.getAsLong();
        final var wasFading = this.fading;
        this.fading = this.run.map(current -> current.afterglow().isFading(now)).orElse(false);
        return wasFading;
    }

    /// Returns the value of the net at an end of a wire; unknown without a simulation.
    Logic value(final String endpoint) {
        return this.run.flatMap(current -> current.compilation().net(endpoint).map(current.simulation()::value))
                .orElse(Logic.UNKNOWN);
    }

    /// Tells whether the simulation halted because of the net at an end of a wire.
    boolean isOscillating(final String endpoint) {
        return this.run.flatMap(current -> current.compilation().net(endpoint)
                .map(current.simulation().oscillatingNets()::contains)).orElse(false);
    }

    /// Tells whether no output drives an input.
    boolean isOpenInput(final String component, final String pin) {
        return this.run.map(current -> current.compilation().openInputs()
                .contains(new Compilation.OpenInput(component, pin))).orElse(false);
    }

    /// Tells whether a dot of a dot matrix is lit or still glows on.
    boolean glows(final String component, final int row, final int column) {
        return this.run.map(current -> current.afterglow().glows(component, row, column, this.clock.getAsLong()))
                .orElse(false);
    }

    /// Presses or releases a button. The change waits until the button has kept its last value long enough.
    void setButton(final String component, final Logic value) {
        this.sourceValues.put(component, value);
        this.run.map(Run::simulation).ifPresent(simulation -> {
            final var last = this.buttonChanges.get(component);
            final var tick = last == null ? simulation.time() : Math.max(simulation.time(), last + BUTTON_TICKS);
            this.buttonChanges.put(component, tick);
            simulation.set(component, value, tick);
        });
    }

    /// Operates a switch.
    void setSource(final String component, final Logic value) {
        this.sourceValues.put(component, value);
        this.run.ifPresent(current -> current.simulation().set(component, value));
    }

    /// Forgets how the switches were set.
    void clearSources() {
        this.sourceValues.clear();
    }

    /// A compiled project and all that runs it.
    private record Run(Compilation compilation, Simulation simulation, Scheduler scheduler, Afterglow afterglow) {
    }
}
