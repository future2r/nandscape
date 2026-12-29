package name.ulbricht.nandscape.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/// Runs a [Netlist] with gate delays. Time is counted in ticks; one tick is one nanosecond.
///
/// At power-up every primitive output gets a random value from a seeded generator, then the circuit settles. Events
/// are processed in the order of their tick, events of the same tick in the order they were scheduled, so a run is
/// deterministic for a given seed. If the circuit has not settled [#SETTLE_LIMIT] ticks after the last input change
/// or clock edge, the simulation halts and marks every net that changed in the last [#OSCILLATION_WINDOW] ticks as
/// oscillating.
public final class Simulation {

    /// Ticks per second of simulation time.
    public static final long TICKS_PER_SECOND = 1_000_000_000L;

    /// Ticks after an input change or clock edge after which a circuit that still changes counts as oscillating.
    public static final long SETTLE_LIMIT = 10_000;

    /// The ticks before the halt in which a net must have changed to count as oscillating.
    public static final long OSCILLATION_WINDOW = 100;

    /// Rounds of the power-up relaxation per gate, after which the remaining changes are left to the event queue.
    private static final int RELAXATION_ROUNDS = 64;

    private enum Kind { OUTPUT, INPUT, CLOCK }

    private record Event(long tick, long sequence, Kind kind, int primitive, Logic value) {
    }

    /// Notified of every change of a net value.
    @FunctionalInterface
    public interface Listener {

        /// Called after a net has changed.
        ///
        /// @param net   the net
        /// @param tick  the time of the change
        /// @param value the new value
        void changed(Net net, long tick, Logic value);
    }

    private final Netlist netlist;
    private final List<Primitive> primitives;
    private final Map<Primitive, Integer> indexes = new HashMap<>();
    private final List<List<Integer>> readers = new ArrayList<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private final Logic[] values;
    private final long[] lastChange;
    private final Logic[] projected;
    private final PriorityQueue<Event> queue = new PriorityQueue<>((a, b) -> a.tick() != b.tick()
            ? Long.compare(a.tick(), b.tick()) : Long.compare(a.sequence(), b.sequence()));

    private long sequence;
    private int pendingSignals;
    private long time;
    private long lastStimulus;
    private long seed;
    private boolean halted;
    private Set<Net> oscillating = Set.of();

    /// Creates a simulation and powers the circuit up.
    ///
    /// @param netlist the circuit
    /// @param seed    the seed for the random values at power-up
    public Simulation(final Netlist netlist, final long seed) {
        this.netlist = netlist;
        this.primitives = netlist.primitives();
        for (var index = 0; index < this.primitives.size(); index++) {
            this.indexes.put(this.primitives.get(index), index);
        }
        for (final var net : netlist.nets()) {
            this.readers.add(netlist.readers(net).stream().map(this.indexes::get).toList());
        }
        this.values = new Logic[netlist.nets().size()];
        this.lastChange = new long[this.values.length];
        this.projected = new Logic[this.primitives.size()];
        powerUp(seed);
    }

    /// Powers the circuit up again: time starts at 0, every output gets a random value, then the circuit settles.
    ///
    /// @param newSeed the seed for the random values
    public void powerUp(final long newSeed) {
        this.seed = newSeed;
        this.queue.clear();
        this.sequence = 0;
        this.pendingSignals = 0;
        this.time = 0;
        this.lastStimulus = 0;
        this.halted = false;
        this.oscillating = Set.of();
        Arrays.fill(this.values, Logic.UNKNOWN);
        Arrays.fill(this.lastChange, 0);

        final var random = new Random(newSeed);
        for (var index = 0; index < this.primitives.size(); index++) {
            final var primitive = this.primitives.get(index);
            final var value = switch (primitive) {
                case final Primitive.Source source -> source.initial();
                case Primitive.Pulse _ -> Logic.ONE;
                case Primitive.Combinational _, Primitive.Clock _ -> Logic.of(random.nextBoolean());
            };
            this.values[primitive.output().index()] = value;
            this.projected[index] = value;
        }
        relax(random);
        for (var index = 0; index < this.primitives.size(); index++) {
            switch (this.primitives.get(index)) {
                case final Primitive.Clock clock -> schedule(clock.halfPeriod(), Kind.CLOCK, index, null);
                case final Primitive.Combinational reader -> evaluate(index, reader);
                case final Primitive.Pulse pulse -> schedule(pulse.duration(), Kind.INPUT, index, Logic.ZERO);
                case Primitive.Source _ -> {
                    // a source keeps its value until the user changes it
                }
            }
        }
    }

    /// Lets the gates settle at power-up without delays: one gate at a time, in a random order, takes the value of
    /// its inputs. Doing so one at a time breaks the symmetry that would let a latch with equal delays oscillate
    /// forever. Circuits that do not settle this way, such as a ring oscillator, keep their last values and go on
    /// in the event queue.
    private void relax(final Random random) {
        final var gates = new ArrayList<Integer>();
        for (var index = 0; index < this.primitives.size(); index++) {
            if (this.primitives.get(index) instanceof Primitive.Combinational) {
                gates.add(index);
            }
        }
        for (var round = 0; round < RELAXATION_ROUNDS; round++) {
            Collections.shuffle(gates, random);
            var changed = false;
            for (final int index : gates) {
                final var gate = (Primitive.Combinational) this.primitives.get(index);
                final var value = gate.evaluate(inputs(gate));
                if (value != this.values[gate.output().index()]) {
                    this.values[gate.output().index()] = value;
                    this.projected[index] = value;
                    changed = true;
                }
            }
            if (!changed) {
                return;
            }
        }
    }

    /// Returns the circuit.
    ///
    /// @return the netlist
    public Netlist netlist() {
        return this.netlist;
    }

    /// Returns the seed of the last power-up.
    ///
    /// @return the seed
    public long seed() {
        return this.seed;
    }

    /// Returns the simulation time.
    ///
    /// @return the time in ticks
    public long time() {
        return this.time;
    }

    /// Returns the value of a net.
    ///
    /// @param net the net
    /// @return the value; unknown for a net without a driver
    public Logic value(final Net net) {
        return this.values[net.index()];
    }

    /// Returns the value of a net.
    ///
    /// @param name the name of the net
    /// @return the value
    public Logic value(final String name) {
        return value(this.netlist.net(name));
    }

    /// Tells whether the circuit has settled: no signal change is on its way. Clock edges still to come do not count.
    ///
    /// @return `true` if no output change and no input change is pending
    public boolean isSettled() {
        return this.pendingSignals == 0;
    }

    /// Tells whether the simulation halted because the circuit oscillates.
    ///
    /// @return `true` after the oscillation guard has struck
    public boolean isHalted() {
        return this.halted;
    }

    /// Returns the nets that changed shortly before the simulation halted.
    ///
    /// @return the oscillating nets, empty while the simulation has not halted
    public Set<Net> oscillatingNets() {
        return this.oscillating;
    }

    /// Lets a halted simulation go on; the oscillation guard starts over from the current time.
    public void resume() {
        this.halted = false;
        this.oscillating = Set.of();
        this.lastStimulus = this.time;
    }

    /// Registers a listener for changes of net values.
    ///
    /// @param listener the listener
    public void addListener(final Listener listener) {
        this.listeners.add(listener);
    }

    /// Removes a listener.
    ///
    /// @param listener the listener
    public void removeListener(final Listener listener) {
        this.listeners.remove(listener);
    }

    /// Sets the value of a source at the current simulation time; the change takes effect with the next run.
    ///
    /// @param source the switch, button or constant
    /// @param value  the new value
    public void set(final Primitive.Source source, final Logic value) {
        schedule(this.time, Kind.INPUT, indexOf(source), value);
    }

    /// Sets the value of a source at the current simulation time.
    ///
    /// @param path  the path of the source
    /// @param value the new value
    /// @throws IllegalArgumentException if the primitive is not a source
    public void set(final String path, final Logic value) {
        set(path, value, this.time);
    }

    /// Sets the value of a source at a later simulation time.
    ///
    /// @param path  the path of the source
    /// @param value the new value
    /// @param tick  when the change takes effect, not before the current simulation time
    /// @throws IllegalArgumentException if the primitive is not a source or the time has passed
    public void set(final String path, final Logic value, final long tick) {
        if (!(this.netlist.primitive(path) instanceof final Primitive.Source source)) {
            throw new IllegalArgumentException(path + " is not a source");
        }
        if (tick < this.time) {
            throw new IllegalArgumentException("Tick " + tick + " has passed");
        }
        schedule(tick, Kind.INPUT, indexOf(source), value);
    }

    /// Processes every event up to a point in time and moves the time there.
    ///
    /// @param tick the time to run to
    public void runUntil(final long tick) {
        while (!this.halted && !this.queue.isEmpty() && this.queue.peek().tick() <= tick) {
            processTick(this.queue.peek().tick());
        }
        if (!this.halted) {
            this.time = Math.max(this.time, tick);
        }
    }

    /// Processes events until no output change and no input change is pending any more, or the simulation halts.
    /// Clock edges on the way are processed too.
    public void runUntilSettled() {
        while (!this.halted && this.pendingSignals > 0) {
            processTick(this.queue.peek().tick());
        }
    }

    /// Advances to the next clock edge, processes it and lets the circuit settle.
    ///
    /// @return `false` if the circuit has no clock; nothing is done then
    public boolean stepToNextClockEdge() {
        final var edge = this.queue.stream().filter(event -> event.kind() == Kind.CLOCK)
                .mapToLong(Event::tick).min();
        if (edge.isEmpty()) {
            return false;
        }
        runUntil(edge.getAsLong());
        runUntilSettled();
        return true;
    }

    /// Returns the time of the next pending event.
    ///
    /// @return the tick, or [Long#MAX_VALUE] if no event is pending
    public long nextEventTime() {
        return this.queue.isEmpty() ? Long.MAX_VALUE : this.queue.peek().tick();
    }

    private void processTick(final long tick) {
        this.time = tick;
        final var affected = new TreeSet<Integer>();
        var outputChanged = false;
        while (!this.queue.isEmpty() && this.queue.peek().tick() == tick) {
            outputChanged |= apply(this.queue.poll(), affected);
        }
        // the gates react before a halt, so that the simulation can go on consistently after resume()
        for (final int index : affected) {
            evaluate(index, (Primitive.Combinational) this.primitives.get(index));
        }
        if (outputChanged && tick - this.lastStimulus > SETTLE_LIMIT) {
            halt(tick);
        }
    }

    /// Carries out one event.
    ///
    /// @return whether it was a gate output that changed its net
    private boolean apply(final Event event, final Set<Integer> affected) {
        final var primitive = this.primitives.get(event.primitive());
        final var net = primitive.output();
        if (event.kind() != Kind.CLOCK) {
            this.pendingSignals--;
        }
        if (event.kind() != Kind.OUTPUT) {
            this.lastStimulus = event.tick();
        }
        return switch (event.kind()) {
            case OUTPUT -> change(net, event.value(), affected);
            case INPUT -> {
                change(net, event.value(), affected);
                yield false;
            }
            case CLOCK -> {
                change(net, this.values[net.index()] == Logic.ONE ? Logic.ZERO : Logic.ONE, affected);
                schedule(event.tick() + ((Primitive.Clock) primitive).halfPeriod(), Kind.CLOCK, event.primitive(),
                        null);
                yield false;
            }
        };
    }

    private boolean change(final Net net, final Logic value, final Set<Integer> affected) {
        final var index = net.index();
        if (this.values[index] == value) {
            return false;
        }
        this.values[index] = value;
        this.lastChange[index] = this.time;
        affected.addAll(this.readers.get(index));
        for (final var listener : this.listeners) {
            listener.changed(net, this.time, value);
        }
        return true;
    }

    private void evaluate(final int index, final Primitive.Combinational gate) {
        final var value = gate.evaluate(inputs(gate));
        if (value != this.projected[index]) {
            this.projected[index] = value;
            schedule(this.time + gate.delay(), Kind.OUTPUT, index, value);
        }
    }

    private List<Logic> inputs(final Primitive.Combinational gate) {
        final var inputs = new ArrayList<Logic>(gate.inputs().size());
        for (final var input : gate.inputs()) {
            inputs.add(this.values[input.index()]);
        }
        return inputs;
    }

    private void halt(final long tick) {
        this.halted = true;
        final var changed = new BitSet();
        for (var index = 0; index < this.lastChange.length; index++) {
            if (this.lastChange[index] > tick - OSCILLATION_WINDOW) {
                changed.set(index);
            }
        }
        this.oscillating = changed.stream().mapToObj(this.netlist.nets()::get)
                .collect(Collectors.toUnmodifiableSet());
    }

    private void schedule(final long tick, final Kind kind, final int primitive, final Logic value) {
        this.queue.add(new Event(tick, this.sequence++, kind, primitive, value));
        if (kind != Kind.CLOCK) {
            this.pendingSignals++;
        }
    }

    private int indexOf(final Primitive primitive) {
        final var index = this.indexes.get(primitive);
        if (index == null) {
            throw new IllegalArgumentException(primitive.path() + " is not part of this simulation");
        }
        return index;
    }
}
