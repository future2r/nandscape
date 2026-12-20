package name.ulbricht.nandscape.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;

/// Records the changes of some nets of a simulation for the logic analyzer, one track per net. A track keeps at most a
/// fixed number of changes; the oldest go first. A trigger marks the first change of one track to a chosen value.
public final class Recorder implements Simulation.Listener {

    /// The default number of changes a track keeps.
    public static final int DEFAULT_CAPACITY = 10_000;

    private final List<Track> tracks = new ArrayList<>();
    private final Map<Net, List<Track>> tracksByNet = new HashMap<>();
    private int triggerTrack = -1;
    private Logic triggerValue = Logic.ONE;
    private OptionalLong triggerTime = OptionalLong.empty();

    /// Starts recording: every track begins with the current value of its net and follows its changes.
    ///
    /// @param simulation the simulation
    /// @param nets       the nets to record, one track each in this order; a net may appear more than once
    /// @param capacity   the number of changes a track keeps, at least 1
    public Recorder(final Simulation simulation, final List<Net> nets, final int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Invalid capacity " + capacity);
        }
        for (final var net : nets) {
            final var track = new Track(capacity);
            track.add(simulation.time(), simulation.value(net));
            this.tracks.add(track);
            this.tracksByNet.computeIfAbsent(net, _ -> new ArrayList<>()).add(track);
        }
        simulation.addListener(this);
    }

    @Override
    public void changed(final Net net, final long tick, final Logic value) {
        final var tracksOfNet = this.tracksByNet.get(net);
        if (tracksOfNet == null) {
            return;
        }
        for (final var track : tracksOfNet) {
            track.add(tick, value);
        }
        if (this.triggerTrack >= 0 && this.triggerTime.isEmpty() && value == this.triggerValue
                && tracksOfNet.contains(this.tracks.get(this.triggerTrack))) {
            this.triggerTime = OptionalLong.of(tick);
        }
    }

    /// Returns the number of tracks.
    ///
    /// @return the number of nets recorded
    public int size() {
        return this.tracks.size();
    }

    /// Returns the value of a track at a point in time.
    ///
    /// @param track the index of the track
    /// @param tick  the point in time
    /// @return the value; unknown before the oldest change the track still keeps
    public Logic value(final int track, final long tick) {
        return this.tracks.get(track).value(tick);
    }

    /// Returns the changes of a track in a span of time, together with the value at its start.
    ///
    /// @param track the index of the track
    /// @param from  the start of the span
    /// @param to    the end of the span
    /// @return the value at `from` as a change at `from`, followed by the changes after `from` up to `to`
    public List<Change> changes(final int track, final long from, final long to) {
        return changes(track, from, to, 1);
    }

    /// Returns the changes of a track in a span of time at a resolution: changes closer together than the resolution
    /// are merged into one busy change, so that the result has at most one entry per step of the resolution.
    ///
    /// @param track      the index of the track
    /// @param from       the start of the span
    /// @param to         the end of the span
    /// @param resolution the shortest time between two entries, at least 1
    /// @return the value at `from` as a change at `from`, followed by the changes after `from` up to `to`; a busy
    ///         change stands for several changes from its time until the next entry and has the last value of them
    public List<Change> changes(final int track, final long from, final long to, final long resolution) {
        return this.tracks.get(track).changes(from, to, Math.max(1, resolution));
    }

    /// Returns the time of the oldest change a track still keeps.
    ///
    /// @param track the index of the track
    /// @return the point in time from which on the track is known
    public long start(final int track) {
        return this.tracks.get(track).tick(0);
    }

    /// Arms the trigger: the next change of the track to the value is marked.
    ///
    /// @param track the index of the track
    /// @param value the value to wait for
    public void arm(final int track, final Logic value) {
        Objects.checkIndex(track, this.tracks.size());
        this.triggerTrack = track;
        this.triggerValue = value;
        this.triggerTime = OptionalLong.empty();
    }

    /// Disarms the trigger and forgets its mark.
    public void disarm() {
        this.triggerTrack = -1;
        this.triggerTime = OptionalLong.empty();
    }

    /// Tells whether the trigger waits for a change.
    ///
    /// @return `true` if armed and not yet triggered
    public boolean isArmed() {
        return this.triggerTrack >= 0 && this.triggerTime.isEmpty();
    }

    /// Returns when the trigger fired.
    ///
    /// @return the time of the marked change, or empty
    public OptionalLong triggerTime() {
        return this.triggerTime;
    }

    /// A change of a net.
    ///
    /// @param tick  the time of the change
    /// @param value the new value
    /// @param busy  whether it stands for several changes in a short time, up to the next change
    public record Change(long tick, Logic value, boolean busy) {

        /// Creates a single change.
        ///
        /// @param tick  the time of the change
        /// @param value the new value
        public Change(final long tick, final Logic value) {
            this(tick, value, false);
        }
    }

    /// The changes of one net in a ring buffer.
    private static final class Track {

        private final long[] ticks;
        private final Logic[] values;
        private int first;
        private int count;

        Track(final int capacity) {
            this.ticks = new long[capacity];
            this.values = new Logic[capacity];
        }

        void add(final long tick, final Logic value) {
            if (this.count > 0 && value(this.count - 1) == value) {
                return;
            }
            if (this.count > 0 && tick(this.count - 1) == tick) {
                // several changes in one tick: only the last counts
                this.values[index(this.count - 1)] = value;
                return;
            }
            if (this.count == this.ticks.length) {
                this.first = (this.first + 1) % this.ticks.length;
                this.count--;
            }
            this.ticks[index(this.count)] = tick;
            this.values[index(this.count)] = value;
            this.count++;
        }

        Logic value(final long tick) {
            final var position = last(tick);
            return position < 0 ? Logic.UNKNOWN : value(position);
        }

        List<Change> changes(final long from, final long to, final long resolution) {
            final var result = new ArrayList<Change>();
            result.add(new Change(from, value(from)));
            var position = Math.max(0, last(from) + 1);
            while (position < this.count && tick(position) <= to) {
                final var tick = tick(position);
                // the last change before the next step; binary search keeps the work per step small
                final var last = Math.max(position, last(Math.min(to, tick + resolution - 1)));
                result.add(new Change(tick, value(last), last > position));
                position = last + 1;
            }
            return result;
        }

        long tick(final int position) {
            return this.ticks[index(position)];
        }

        private Logic value(final int position) {
            return this.values[index(position)];
        }

        /// Finds the last change at or before a point in time.
        private int last(final long tick) {
            var low = 0;
            var high = this.count - 1;
            var found = -1;
            while (low <= high) {
                final var middle = (low + high) >>> 1;
                if (tick(middle) <= tick) {
                    found = middle;
                    low = middle + 1;
                } else {
                    high = middle - 1;
                }
            }
            return found;
        }

        private int index(final int position) {
            return (this.first + position) % this.ticks.length;
        }
    }
}
