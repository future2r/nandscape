package name.ulbricht.nandscape.sim;

/// Lets simulation time follow wall-clock time while the simulation runs. In real time one second of wall-clock
/// time is one second of simulation time. In slow motion signals travel at a given number of ticks per second, so
/// the user can watch them; the time in which nothing happens between two clock edges still passes in real time.
/// The caller passes the wall-clock time, so the scheduler needs no timer of its own; the view calls
/// [#frame(long)] once per frame.
public final class Scheduler {

    private final Simulation simulation;
    private boolean running;
    private long lastFrame;
    private long ticksPerSecond = Simulation.TICKS_PER_SECOND;
    /// The part of a tick left over from the last frame in slow motion, in ticks × [Simulation#TICKS_PER_SECOND].
    private long carry;

    /// Creates a paused scheduler that runs in real time.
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

    /// Returns how fast signals travel.
    ///
    /// @return ticks of simulation time per second of wall-clock time; [Simulation#TICKS_PER_SECOND] is real time
    public long ticksPerSecond() {
        return this.ticksPerSecond;
    }

    /// Sets how fast signals travel.
    ///
    /// @param newTicksPerSecond ticks of simulation time per second of wall-clock time, at least 1 and at most
    ///                          [Simulation#TICKS_PER_SECOND] for real time
    /// @throws IllegalArgumentException if the value is out of range
    public void setTicksPerSecond(final long newTicksPerSecond) {
        if (newTicksPerSecond < 1 || newTicksPerSecond > Simulation.TICKS_PER_SECOND) {
            throw new IllegalArgumentException("Invalid speed " + newTicksPerSecond);
        }
        this.ticksPerSecond = newTicksPerSecond;
        this.carry = 0;
    }

    /// Starts or continues the simulation.
    ///
    /// @param nanoTime the current wall-clock time in nanoseconds, as from [System#nanoTime()]
    public void start(final long nanoTime) {
        if (this.simulation.isHalted()) {
            this.simulation.resume();
        }
        this.running = true;
        this.lastFrame = nanoTime;
    }

    /// Pauses the simulation; simulation time stands still.
    public void pause() {
        this.running = false;
    }

    /// Advances the simulation by the wall-clock time since the last frame. Pauses when the simulation halts
    /// because the circuit oscillates.
    ///
    /// @param nanoTime the current wall-clock time in nanoseconds
    public void frame(final long nanoTime) {
        if (!this.running) {
            return;
        }
        var elapsed = Math.max(0, nanoTime - this.lastFrame);
        this.lastFrame = nanoTime;
        if (this.ticksPerSecond == Simulation.TICKS_PER_SECOND) {
            this.simulation.runUntil(this.simulation.time() + elapsed);
        } else {
            while (elapsed > 0 && !this.simulation.isHalted()) {
                if (this.simulation.isSettled()) {
                    // nothing travels: wait in real time for the next event, which may start signals that travel
                    // slowly in the next round
                    final var target = Math.min(this.simulation.time() + elapsed, this.simulation.nextEventTime());
                    elapsed -= target - this.simulation.time();
                    this.simulation.runUntil(target);
                } else {
                    final var scaled = elapsed * this.ticksPerSecond + this.carry;
                    this.carry = scaled % Simulation.TICKS_PER_SECOND;
                    this.simulation.runUntil(this.simulation.time() + scaled / Simulation.TICKS_PER_SECOND);
                    elapsed = 0;
                }
            }
        }
        if (this.simulation.isHalted()) {
            this.running = false;
        }
    }

    /// Advances to the next clock edge and lets the circuit settle at once, also while paused, in slow motion and
    /// after a halt.
    ///
    /// @param nanoTime the current wall-clock time in nanoseconds
    /// @return `false` if the circuit has no clock
    public boolean step(final long nanoTime) {
        if (this.simulation.isHalted()) {
            this.simulation.resume();
        }
        final var stepped = this.simulation.stepToNextClockEdge();
        if (this.simulation.isHalted()) {
            this.running = false;
        }
        this.lastFrame = nanoTime;
        this.carry = 0;
        return stepped;
    }
}
