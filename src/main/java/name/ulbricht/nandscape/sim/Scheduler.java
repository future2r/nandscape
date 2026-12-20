package name.ulbricht.nandscape.sim;

/// Lets simulation time follow wall-clock time while the simulation runs: one second of wall-clock time is one
/// second of simulation time. The caller passes the wall-clock time, so the scheduler needs no timer of its own; the
/// view calls [#frame(long)] once per frame.
public final class Scheduler {

    private final Simulation simulation;
    private boolean running;
    private long wallStart;
    private long simulationStart;

    /// Creates a paused scheduler.
    ///
    /// @param simulation the simulation to drive
    public Scheduler(final Simulation simulation) {
        this.simulation = simulation;
    }

    /// Tells whether the simulation runs.
    ///
    /// @return `true` while running
    public boolean isRunning() {
        return this.running;
    }

    /// Starts or continues the simulation.
    ///
    /// @param nanoTime the current wall-clock time in nanoseconds, as from [System#nanoTime()]
    public void start(final long nanoTime) {
        if (this.simulation.isHalted()) {
            this.simulation.resume();
        }
        this.running = true;
        anchor(nanoTime);
    }

    /// Pauses the simulation; simulation time stands still.
    public void pause() {
        this.running = false;
    }

    /// Processes every event up to the simulation time that corresponds to the wall-clock time. Pauses when the
    /// simulation halts because the circuit oscillates.
    ///
    /// @param nanoTime the current wall-clock time in nanoseconds
    public void frame(final long nanoTime) {
        if (!this.running) {
            return;
        }
        this.simulation.runUntil(this.simulationStart + Math.max(0, nanoTime - this.wallStart));
        if (this.simulation.isHalted()) {
            this.running = false;
        }
    }

    /// Advances to the next clock edge and lets the circuit settle, also while paused.
    ///
    /// @param nanoTime the current wall-clock time in nanoseconds
    /// @return `false` if the circuit has no clock
    public boolean step(final long nanoTime) {
        final var stepped = this.simulation.stepToNextClockEdge();
        if (this.simulation.isHalted()) {
            this.running = false;
        }
        anchor(nanoTime);
        return stepped;
    }

    private void anchor(final long nanoTime) {
        this.wallStart = nanoTime;
        this.simulationStart = this.simulation.time();
    }
}
