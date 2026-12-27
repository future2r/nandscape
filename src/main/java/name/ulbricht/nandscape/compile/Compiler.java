package name.ulbricht.nandscape.compile;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import name.ulbricht.nandscape.compile.CompileException.Problem;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.RomContent;
import name.ulbricht.nandscape.sim.GateType;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Net;
import name.ulbricht.nandscape.sim.Netlist;
import name.ulbricht.nandscape.sim.Primitive;

/// Flattens a hierarchical project into one [Netlist].
///
/// Every primitive keeps its hierarchical path, made of the component ids from the main circuit down, separated by
/// `/`, for example `counter/ff2/nand3`. A net is named after the output pin that drives it, or after one of its
/// pins if nothing drives it. Pins of the types `input-pin` and `output-pin` connect an instance with the inside of
/// its circuit and disappear in the netlist.
public final class Compiler {

    private static final String DELAY = "delay";
    private static final String INPUTS = "inputs";
    private static final String FREQUENCY = "frequency";
    private static final String INITIAL = "initial";
    private static final String VALUE = "value";
    private static final String NAME = "name";
    private static final String GROUP = "group";
    private static final String BIT = "bit";
    private static final int MAX_BIT = 15;
    private static final String LAMPS = "lamps";
    /// How long a power-on reset holds its output at 1.
    private static final long POWER_ON_TICKS = 100;
    private static final double DEFAULT_FREQUENCY = 1;
    private static final String ADDRESS_BITS = "address-bits";
    private static final String DATA_BITS = "data-bits";
    private static final int DEFAULT_BITS = 4;
    private static final int MAX_BITS = 8;
    private static final String SIZE = "size";
    private static final String SMALL_MATRIX = "5x7";
    private static final String LARGE_MATRIX = "8x8";
    private static final int SMALL_MATRIX_COLUMNS = 5;

    private final CircuitLibrary library;

    /// Creates a compiler.
    ///
    /// @param library the built-in circuits that `lib:` types refer to
    public Compiler(final CircuitLibrary library) {
        this.library = library;
    }

    /// Compiles a project, starting at its main circuit.
    ///
    /// @param project the project
    /// @return the netlist and what belongs to it
    /// @throws CompileException if the project cannot be compiled
    public Compilation compile(final Project project) throws CompileException {
        final var main = project.mainCircuit()
                .orElseThrow(() -> new CompileException(Problem.NO_MAIN, project.main()));
        return new Run(project).compile(main);
    }

    /// A primitive found while expanding the hierarchy.
    private record Found(String path, PrimitiveType type, Component component, List<String> inputs,
            List<String> outputs) {

        Properties properties() {
            return new Properties(this.path, this.component);
        }
    }

    /// Reads the properties of the component at a path; an invalid value cannot be compiled.
    private record Properties(String path, Component component) {

        int integer(final String name, final int defaultValue, final int min, final int max) throws CompileException {
            final var text = this.component.property(name);
            if (text.isEmpty()) {
                return defaultValue;
            }
            try {
                final var value = Integer.parseInt(text.get().strip());
                if (value >= min && value <= max) {
                    return value;
                }
            } catch (NumberFormatException _) {
                // reported below
            }
            throw invalid(name, text.get());
        }

        int delay() throws CompileException {
            return integer(DELAY, 1, Primitive.MIN_DELAY, Primitive.MAX_DELAY);
        }

        int bits(final String name) throws CompileException {
            return integer(name, DEFAULT_BITS, 1, MAX_BITS);
        }

        Logic logic(final String name) throws CompileException {
            final var text = this.component.property(name).orElse("0").strip();
            return switch (text) {
                case "0" -> Logic.ZERO;
                case "1" -> Logic.ONE;
                default -> throw invalid(name, text);
            };
        }

        double frequency() throws CompileException {
            final var text = this.component.property(FREQUENCY);
            if (text.isEmpty()) {
                return DEFAULT_FREQUENCY;
            }
            try {
                final var value = Double.parseDouble(text.get().strip());
                if (value >= Primitive.MIN_FREQUENCY && value <= Primitive.MAX_FREQUENCY) {
                    return value;
                }
            } catch (NumberFormatException _) {
                // reported below
            }
            throw invalid(FREQUENCY, text.get());
        }

        int matrixColumns() throws CompileException {
            final var size = this.component.property(SIZE).orElse(SMALL_MATRIX).strip();
            return switch (size) {
                case SMALL_MATRIX -> SMALL_MATRIX_COLUMNS;
                case LARGE_MATRIX -> MAX_BITS;
                default -> throw invalid(SIZE, size);
            };
        }

        RomContent romContent() throws CompileException {
            final var text = this.component.property(RomContent.PROPERTY).orElse("");
            try {
                return RomContent.parse(text);
            } catch (IllegalArgumentException _) {
                throw invalid(RomContent.PROPERTY, text);
            }
        }

        private CompileException invalid(final String name, final String text) {
            return new CompileException(Problem.INVALID_PROPERTY, this.path, name, text);
        }
    }

    /// The state of one compilation.
    private final class Run {

        private final Project project;

        /// Every pin and junction of the expanded hierarchy, with its index for the union-find.
        private final Map<String, Integer> terminals = new LinkedHashMap<>();
        private final List<Integer> parents = new ArrayList<>();
        private final List<Found> found = new ArrayList<>();
        private final Deque<String> stack = new ArrayDeque<>();

        /// The driving pin of every net that has one, by the root of the net.
        private final Map<Integer, String> drivers = new HashMap<>();
        /// The name of every net, by the root of the net.
        private final Map<Integer, String> names = new HashMap<>();
        private final Netlist.Builder builder = Netlist.builder();

        Run(final Project project) {
            this.project = project;
        }

        Compilation compile(final Circuit main) throws CompileException {
            expand(main, main.id(), "");
            findDrivers();
            nameNets();
            for (final var primitive : this.found) {
                build(primitive);
            }
            final var pins = new HashMap<String, Net>();
            for (final var pin : this.terminals.keySet()) {
                pins.put(pin, net(pin));
            }
            final var probes = probes();
            final var matrices = matrices();
            return new Compilation(this.builder.build(), pins, openInputs(), probes, matrices);
        }

        private void findDrivers() throws CompileException {
            for (final var primitive : this.found) {
                for (final var output : primitive.outputs()) {
                    final var previous = this.drivers.putIfAbsent(root(output), output);
                    if (previous != null) {
                        throw new CompileException(Problem.TWO_DRIVERS, previous, output);
                    }
                }
            }
        }

        /// Names every net after the driving pin, or else after its first pin.
        private void nameNets() {
            this.names.putAll(this.drivers);
            for (final var key : this.terminals.keySet()) {
                this.names.putIfAbsent(root(key), key);
            }
        }

        private String netName(final String pin) {
            return this.names.get(root(pin));
        }

        private Net net(final String pin) {
            return this.builder.net(netName(pin));
        }

        private List<Net> nets(final List<String> pins) {
            return pins.stream().map(this::net).toList();
        }

        private List<Compilation.OpenInput> openInputs() {
            final var openInputs = new ArrayList<Compilation.OpenInput>();
            for (final var primitive : this.found) {
                for (final var input : primitive.inputs()) {
                    if (!this.drivers.containsKey(root(input))) {
                        openInputs.add(new Compilation.OpenInput(primitive.path(), pinName(input)));
                    }
                }
            }
            return openInputs;
        }

        private List<Compilation.Probe> probes() throws CompileException {
            final var probes = new ArrayList<Compilation.Probe>();
            for (final var primitive : this.found) {
                if (primitive.type() == PrimitiveType.PROBE) {
                    final var component = primitive.component();
                    probes.add(new Compilation.Probe(primitive.path(),
                            component.property(NAME).orElse(component.id()),
                            component.property(GROUP).orElse("").strip(),
                            primitive.properties().integer(BIT, 0, 0, MAX_BIT),
                            net(primitive.inputs().getFirst())));
                }
            }
            return probes;
        }

        private List<Compilation.Matrix> matrices() {
            final var matrices = new ArrayList<Compilation.Matrix>();
            for (final var primitive : this.found) {
                if (primitive.type() == PrimitiveType.DOT_MATRIX) {
                    final var rows = new ArrayList<Net>();
                    final var columns = new ArrayList<Net>();
                    for (final var input : primitive.inputs()) {
                        (pinName(input).startsWith("R") ? rows : columns).add(net(input));
                    }
                    matrices.add(new Compilation.Matrix(primitive.path(), rows, columns));
                }
            }
            return matrices;
        }

        /// Adds a primitive to the netlist.
        private void build(final Found primitive) throws CompileException {
            final var path = primitive.path();
            final var properties = primitive.properties();
            final var output = primitive.outputs().isEmpty() ? null : netName(primitive.outputs().getFirst());
            switch (primitive.type()) {
                case NOT, AND, OR, NAND, NOR, XOR -> this.builder.add(new Primitive.Gate(path,
                        GateType.valueOf(primitive.type().name()), nets(primitive.inputs()),
                        this.builder.net(output), properties.delay()));
                case SWITCH -> this.builder.source(path, output, properties.logic(INITIAL));
                case CONSTANT -> this.builder.source(path, output, properties.logic(VALUE));
                case BUTTON -> this.builder.source(path, output, Logic.ZERO);
                case CLOCK -> this.builder.clock(path, output, properties.frequency());
                case POWER_ON_RESET -> this.builder.pulse(path, output, POWER_ON_TICKS);
                case ROM -> buildRom(primitive);
                case LED, SEVEN_SEGMENT, INPUT_PIN, OUTPUT_PIN, NOTE, PROBE, TRAFFIC_LIGHT, DOT_MATRIX -> {
                    // read only, or pass-through: nothing to simulate
                }
                default -> throw new IllegalStateException(primitive.type().name());
            }
        }

        /// Adds one primitive for every data bit of a ROM.
        private void buildRom(final Found primitive) throws CompileException {
            final var addresses = nets(primitive.inputs());
            final var delay = primitive.properties().delay();
            final var bits = primitive.outputs().size();
            final var words = primitive.properties().romContent().fit(addresses.size(), bits).words();
            for (var bit = 0; bit < bits; bit++) {
                final var pin = primitive.outputs().get(bit);
                this.builder.add(new Primitive.Rom(pin, addresses, net(pin), delay, words, bit));
            }
        }

        private void expand(final Circuit circuit, final String key, final String prefix) throws CompileException {
            if (this.stack.contains(key)) {
                final var chain = new ArrayList<>(this.stack.reversed());
                chain.subList(0, chain.indexOf(key)).clear();
                chain.add(key);
                throw new CompileException(Problem.RECURSION, String.join(" → ", chain));
            }
            this.stack.push(key);
            checkPinNames(circuit);
            for (final var component : circuit.components()) {
                final var path = prefix + component.id();
                final var primitive = component.primitive();
                if (primitive.isPresent()) {
                    addFound(component, primitive.get(), path);
                } else {
                    final var inner = resolve(component, path);
                    expand(inner, component.type(), path + "/");
                    for (final var pin : inner.inputPins()) {
                        union(path + "." + Circuit.pinName(pin), path + "/" + pin.id() + ".Y");
                    }
                    for (final var pin : inner.outputPins()) {
                        union(path + "." + Circuit.pinName(pin), path + "/" + pin.id() + ".A");
                    }
                }
            }
            for (final var wire : circuit.wires()) {
                union(terminal(circuit, wire.from(), prefix), terminal(circuit, wire.to(), prefix));
            }
            this.stack.pop();
        }

        private void addFound(final Component component, final PrimitiveType type, final String path)
                throws CompileException {
            final var inputs = new ArrayList<String>();
            for (final var pin : type.inputs(inputCount(component, type, path))) {
                inputs.add(path + "." + pin);
                index(path + "." + pin);
            }
            final var outputs = type.outputs(type == PrimitiveType.ROM
                    ? new Properties(path, component).bits(DATA_BITS) : 0);
            for (final var pin : outputs) {
                index(path + "." + pin);
            }
            final var drives = type != PrimitiveType.INPUT_PIN && !outputs.isEmpty();
            // an output pin passes its net through to the instance instead of reading it
            final var reads = type != PrimitiveType.OUTPUT_PIN;
            this.found.add(new Found(path, type, component, reads ? inputs : List.of(),
                    drives ? outputs.stream().map(pin -> path + "." + pin).toList() : List.of()));
        }

        private int inputCount(final Component component, final PrimitiveType type, final String path)
                throws CompileException {
            final var properties = new Properties(path, component);
            return switch (type) {
                case AND, OR, NAND, NOR, XOR -> {
                    final var gate = GateType.valueOf(type.name());
                    yield properties.integer(INPUTS, 2, gate.minInputs(), gate.maxInputs());
                }
                case TRAFFIC_LIGHT -> properties.integer(LAMPS, 3, 2, 3);
                case ROM -> properties.bits(ADDRESS_BITS);
                case DOT_MATRIX -> properties.matrixColumns();
                default -> 1;
            };
        }

        private Circuit resolve(final Component component, final String path) throws CompileException {
            final var type = component.type();
            final var circuit = type.startsWith(Component.LIBRARY_PREFIX)
                    ? Compiler.this.library.find(type.substring(Component.LIBRARY_PREFIX.length()))
                    : this.project.circuit(type);
            return circuit.orElseThrow(() -> new CompileException(Problem.UNKNOWN_TYPE, path, type));
        }

        private void checkPinNames(final Circuit circuit) throws CompileException {
            final var names = new HashSet<String>();
            final var pins = new ArrayList<>(circuit.inputPins());
            pins.addAll(circuit.outputPins());
            for (final var pin : pins) {
                if (!names.add(Circuit.pinName(pin))) {
                    throw new CompileException(Problem.DUPLICATE_PIN, circuit.id(), Circuit.pinName(pin));
                }
            }
        }

        private String terminal(final Circuit circuit, final Endpoint endpoint, final String prefix)
                throws CompileException {
            return switch (endpoint) {
                case final Endpoint.PinEnd pin -> {
                    if (circuit.component(pin.component()).isEmpty()) {
                        throw new CompileException(Problem.UNKNOWN_COMPONENT, circuit.id(), pin.text());
                    }
                    final var key = prefix + pin.text();
                    if (!this.terminals.containsKey(key)) {
                        throw new CompileException(Problem.UNKNOWN_PIN, circuit.id(), pin.text());
                    }
                    yield key;
                }
                case final Endpoint.JunctionEnd junction -> {
                    if (circuit.junction(junction.junction()).isEmpty()) {
                        throw new CompileException(Problem.UNKNOWN_JUNCTION, circuit.id(), junction.junction());
                    }
                    final var key = prefix + junction.junction();
                    index(key);
                    yield key;
                }
            };
        }

        private int index(final String key) {
            return this.terminals.computeIfAbsent(key, k -> {
                this.parents.add(this.parents.size());
                return this.parents.size() - 1;
            });
        }

        private int root(final String key) {
            var node = index(key);
            while (this.parents.get(node) != node) {
                final int parent = this.parents.get(node);
                this.parents.set(node, this.parents.get(parent));
                node = parent;
            }
            return node;
        }

        private void union(final String a, final String b) {
            final var rootA = root(a);
            final var rootB = root(b);
            if (rootA != rootB) {
                this.parents.set(Math.max(rootA, rootB), Math.min(rootA, rootB));
            }
        }
    }

    /// Returns the name of a pin without the path of its primitive.
    private static String pinName(final String pin) {
        return pin.substring(pin.lastIndexOf('.') + 1);
    }
}
