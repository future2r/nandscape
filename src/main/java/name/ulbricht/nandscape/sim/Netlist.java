package name.ulbricht.nandscape.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/// A flat circuit: nets and the primitives that drive them. Every net has at most one driver; a net without a driver
/// reads unknown. A netlist does not change once it is built.
public final class Netlist {

    private final List<Net> nets;
    private final List<Primitive> primitives;
    private final Map<String, Net> netsByName;
    private final Map<String, Primitive> primitivesByPath;
    private final Primitive[] drivers;
    private final List<List<Primitive.Combinational>> readers;

    private Netlist(final Builder builder) {
        this.nets = List.copyOf(builder.nets);
        this.primitives = List.copyOf(builder.primitives);
        this.netsByName = Map.copyOf(builder.netsByName);
        this.primitivesByPath = Map.copyOf(builder.primitivesByPath);
        this.drivers = new Primitive[this.nets.size()];
        this.readers = new ArrayList<>(this.nets.size());
        for (var index = 0; index < this.nets.size(); index++) {
            this.readers.add(new ArrayList<>());
        }
        for (final var primitive : this.primitives) {
            final var output = primitive.output().index();
            if (this.drivers[output] != null) {
                throw new IllegalArgumentException("Net " + primitive.output() + " has two drivers: "
                        + this.drivers[output].path() + " and " + primitive.path());
            }
            this.drivers[output] = primitive;
            if (primitive instanceof final Primitive.Combinational reader) {
                for (final var input : reader.inputs()) {
                    final var list = this.readers.get(input.index());
                    if (!list.contains(reader)) {
                        list.add(reader);
                    }
                }
            }
        }
    }

    /// Starts a new netlist.
    ///
    /// @return an empty builder
    public static Builder builder() {
        return new Builder();
    }

    /// Returns all nets.
    ///
    /// @return the nets, in the order of their index
    public List<Net> nets() {
        return this.nets;
    }

    /// Returns all primitives.
    ///
    /// @return the primitives, in the order they were added
    public List<Primitive> primitives() {
        return this.primitives;
    }

    /// Looks up a net.
    ///
    /// @param name the name of the net
    /// @return the net
    /// @throws IllegalArgumentException if there is no net of that name
    public Net net(final String name) {
        final var net = this.netsByName.get(name);
        if (net == null) {
            throw new IllegalArgumentException("No net " + name);
        }
        return net;
    }

    /// Looks up a primitive.
    ///
    /// @param path the path of the primitive
    /// @return the primitive
    /// @throws IllegalArgumentException if there is no primitive with that path
    public Primitive primitive(final String path) {
        final var primitive = this.primitivesByPath.get(path);
        if (primitive == null) {
            throw new IllegalArgumentException("No primitive " + path);
        }
        return primitive;
    }

    /// Returns the primitive that drives a net.
    ///
    /// @param net the net
    /// @return the driver, or empty if the net has none
    public Optional<Primitive> driver(final Net net) {
        return Optional.ofNullable(this.drivers[net.index()]);
    }

    /// Returns the gates and ROM bits that read a net.
    ///
    /// @param net the net
    /// @return the readers, each once
    public List<Primitive.Combinational> readers(final Net net) {
        return List.copyOf(this.readers.get(net.index()));
    }

    /// Collects nets and primitives.
    public static final class Builder {

        private final List<Net> nets = new ArrayList<>();
        private final List<Primitive> primitives = new ArrayList<>();
        private final Map<String, Net> netsByName = new LinkedHashMap<>();
        private final Map<String, Primitive> primitivesByPath = new HashMap<>();

        private Builder() {
        }

        /// Returns the net of a name, created on first use.
        ///
        /// @param name the name of the net
        /// @return the net
        public Net net(final String name) {
            return this.netsByName.computeIfAbsent(name, n -> {
                final var net = new Net(this.nets.size(), n);
                this.nets.add(net);
                return net;
            });
        }

        /// Adds a gate whose input and output nets are given by name.
        ///
        /// @param path   the hierarchical path
        /// @param type   the logic function
        /// @param delay  the delay in ticks
        /// @param output the name of the output net
        /// @param inputs the names of the input nets
        /// @return this builder
        public Builder gate(final String path, final GateType type, final int delay, final String output,
                final String... inputs) {
            final var inputNets = new ArrayList<Net>(inputs.length);
            for (final var input : inputs) {
                inputNets.add(net(input));
            }
            return add(new Primitive.Gate(path, type, inputNets, net(output), delay));
        }

        /// Adds a source: a switch, a button or a constant.
        ///
        /// @param path    the hierarchical path
        /// @param output  the name of the output net
        /// @param initial the value at power-up
        /// @return this builder
        public Builder source(final String path, final String output, final Logic initial) {
            return add(new Primitive.Source(path, net(output), initial));
        }

        /// Adds a clock.
        ///
        /// @param path      the hierarchical path
        /// @param output    the name of the output net
        /// @param frequency the frequency in Hz
        /// @return this builder
        public Builder clock(final String path, final String output, final double frequency) {
            return add(new Primitive.Clock(path, net(output), frequency));
        }

        /// Adds a power-on reset.
        ///
        /// @param path     the hierarchical path
        /// @param output   the name of the output net
        /// @param duration how long the output stays 1, in ticks
        /// @return this builder
        public Builder pulse(final String path, final String output, final long duration) {
            return add(new Primitive.Pulse(path, net(output), duration));
        }

        /// Adds a primitive whose nets were created by this builder.
        ///
        /// @param primitive the primitive
        /// @return this builder
        /// @throws IllegalArgumentException if the path is already used
        public Builder add(final Primitive primitive) {
            if (this.primitivesByPath.putIfAbsent(primitive.path(), primitive) != null) {
                throw new IllegalArgumentException("Duplicate primitive " + primitive.path());
            }
            this.primitives.add(primitive);
            return this;
        }

        /// Builds the netlist.
        ///
        /// @return the netlist
        /// @throws IllegalArgumentException if a net has two drivers
        public Netlist build() {
            return new Netlist(this);
        }
    }
}
