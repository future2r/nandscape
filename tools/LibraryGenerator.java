import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.io.ProjectWriter;
import name.ulbricht.nandscape.model.*;

/// Generates the circuits of the built-in library and the examples of nandscape: it places the components in the
/// columns given below, routes every net with one track per channel between two columns (straight along free rows
/// to later columns, along a lane below the components for connections back to the left) and orders the tracks so
/// that few wires cross.
///
/// Run it from the project root after `mvnw compile` with
/// `java -cp target/classes tools/LibraryGenerator.java`. It overwrites the files in `library/` and `examples/` of
/// the resources; `BuiltInLibraryTest` checks their function and layout.
public final class LibraryGenerator {

    private static final Path LIBRARY_DIRECTORY = Path.of("src/main/resources/name/ulbricht/nandscape/library");
    private static final Path EXAMPLE_DIRECTORY = Path.of("src/main/resources/name/ulbricht/nandscape/examples");

    record Part(String id, String type, int col, int y, Map<String, String> props) {
        Component component(final int x) {
            return new Component(id, type, x, y, props);
        }
    }

    record Sink(String end, boolean lane) {
    }

    record Net(String from, List<Sink> to) {
    }

    static final class Def {
        final String id;
        final String name;
        final List<Part> parts = new ArrayList<>();
        final List<Net> nets = new ArrayList<>();

        Def(final String id, final String name) {
            this.id = id;
            this.name = name;
        }

        Def part(final String id, final String type, final int col, final int y, final String... props) {
            final var map = new LinkedHashMap<String, String>();
            for (var i = 0; i < props.length; i += 2) {
                map.put(props[i], props[i + 1]);
            }
            parts.add(new Part(id, type, col, y, map));
            return this;
        }

        Def in(final String id, final String name, final int col, final int y) {
            return part(id, "input-pin", col, y, "name", name);
        }

        Def out(final String id, final String name, final int col, final int y) {
            return part(id, "output-pin", col, y, "name", name);
        }

        /// A sink starting with `~` goes along a lane below the components.
        Def net(final String from, final String... to) {
            nets.add(new Net(from, Arrays.stream(to).map(t -> t.startsWith("~") ? new Sink(t.substring(1), true)
                    : new Sink(t, false)).toList()));
            return this;
        }
    }

    static final Map<String, Circuit> LIBRARY = new HashMap<>();

    static Footprint footprint(final Component c) {
        return Footprint.of(c, c.type().startsWith("lib:") ? Optional.of(LIBRARY.get(c.type())) : Optional.empty());
    }

    // ---- geometry helpers ----

    record P(int x, int y) {
    }

    record Pad(Part part, Footprint.Pad pad) {
    }

    enum Kind { ADJ, FEED, LANE }

    record Route(Pad pad, int col, int row, Kind kind, int channel) {
    }

    static Circuit layout(final Def def) {
        final var byId = new HashMap<String, Part>();
        def.parts.forEach(p -> byId.put(p.id(), p));
        final var columns = def.parts.stream().mapToInt(Part::col).max().orElse(0) + 1;
        final var colWidth = new int[columns];
        var maxBottom = 0;
        for (final var p : def.parts) {
            final var fp = footprint(p.component(0));
            colWidth[p.col()] = Math.max(colWidth[p.col()], fp.width());
            maxBottom = Math.max(maxBottom, p.y() + fp.height());
        }
        // per net: source, routes
        record Plan(Net net, Pad src, int srcCol, int srcRow, List<Route> routes, boolean straight, int lane,
                Map<Integer, TreeSet<Integer>> rows, int feedEnd) {
        }
        final var plans = new ArrayList<Plan>();
        var lanes = 0;
        for (final var net : def.nets) {
            final var src = pad(byId, net.from());
            final var srcRow = src.part().y() + src.pad().y();
            final var cs = src.part().col();
            final var routes = new ArrayList<Route>();
            var needsLane = false;
            for (final var sink : net.to()) {
                final var pad = pad(byId, sink.end());
                final var ck = pad.part().col();
                final var row = pad.part().y() + pad.pad().y();
                final Kind kind;
                if (ck == cs + 1 && !sink.lane()) {
                    kind = Kind.ADJ;
                } else if (ck > cs + 1 && !sink.lane()) {
                    kind = Kind.FEED;
                } else {
                    kind = Kind.LANE;
                    needsLane = true;
                }
                if (ck - 1 < 0) {
                    throw new IllegalStateException(def.id + ": sink in column 0: " + sink.end());
                }
                routes.add(new Route(pad, ck, row, kind, kind == Kind.ADJ ? cs : ck - 1));
            }
            final var straight = routes.size() == 1 && routes.getFirst().kind() == Kind.ADJ
                    && routes.getFirst().row() == srcRow;
            final var lane = needsLane ? maxBottom + 2 + lanes++ : -1;
            final var rows = new TreeMap<Integer, TreeSet<Integer>>();
            var feedEnd = cs - 1;
            if (!straight) {
                for (final var r : routes) {
                    rows.computeIfAbsent(r.channel(), _ -> new TreeSet<>()).add(r.row());
                    switch (r.kind()) {
                        case ADJ -> rows.get(r.channel()).add(srcRow);
                        case FEED -> {
                            rows.get(r.channel()).add(srcRow);
                            feedEnd = Math.max(feedEnd, r.channel());
                        }
                        case LANE -> {
                            rows.get(r.channel()).add(lane);
                            rows.computeIfAbsent(cs, _ -> new TreeSet<>()).add(srcRow);
                            rows.get(cs).add(lane);
                        }
                    }
                }
                // feed-through: the source row must be free in the columns it crosses
                for (var c = cs + 1; c <= feedEnd; c++) {
                    for (final var p : def.parts) {
                        if (p.col() == c) {
                            final var fp = footprint(p.component(0));
                            if (srcRow >= p.y() && srcRow <= p.y() + fp.height()) {
                                throw new IllegalStateException(def.id + ": row " + srcRow + " of " + net.from()
                                        + " blocked by " + p.id());
                            }
                        }
                    }
                }
            }
            plans.add(new Plan(net, src, cs, srcRow, routes, straight, lane, new HashMap<>(rows), feedEnd));
        }
        // horizontal presence per channel and row: net -> LEFT / RIGHT flags
        final var left = new HashMap<Integer, Map<Integer, Set<Integer>>>(); // channel -> row -> nets
        final var right = new HashMap<Integer, Map<Integer, Set<Integer>>>();
        for (var n = 0; n < plans.size(); n++) {
            final var plan = plans.get(n);
            if (plan.straight()) {
                add(left, plan.srcCol(), plan.srcRow(), n);
                add(right, plan.srcCol(), plan.srcRow(), n);
                continue;
            }
            // the source row runs from the source pad through every channel up to the last one that has it
            final var lastWithSrcRow = plan.rows().entrySet().stream().filter(e -> e.getValue().contains(
                    plan.srcRow())).mapToInt(Map.Entry::getKey).max().orElse(plan.srcCol());
            for (var c = plan.srcCol(); c <= lastWithSrcRow; c++) {
                add(left, c, plan.srcRow(), n);
                if (c < lastWithSrcRow) {
                    add(right, c, plan.srcRow(), n);
                }
            }
            for (final var r : plan.routes()) {
                add(right, r.channel(), r.row(), n);
            }
        }
        // track order per channel
        final var tracks = new HashMap<Integer, List<Integer>>(); // channel -> nets in track order
        for (var c = 0; c < columns; c++) {
            final var users = new TreeSet<Integer>();
            for (var n = 0; n < plans.size(); n++) {
                if (plans.get(n).rows().containsKey(c)) {
                    users.add(n);
                }
            }
            final var before = new HashMap<Integer, Set<Integer>>();
            users.forEach(u -> before.put(u, new HashSet<>()));
            final var rowsInChannel = new TreeSet<Integer>();
            rowsInChannel.addAll(left.getOrDefault(c, Map.of()).keySet());
            rowsInChannel.addAll(right.getOrDefault(c, Map.of()).keySet());
            for (final var row : rowsInChannel) {
                final var ls = left.getOrDefault(c, Map.of()).getOrDefault(row, Set.of());
                final var rs = right.getOrDefault(c, Map.of()).getOrDefault(row, Set.of());
                final var all = new HashSet<Integer>(ls);
                all.addAll(rs);
                if (all.size() < 2) {
                    continue;
                }
                for (final var a : all) {
                    for (final var b : all) {
                        if (a.equals(b)) {
                            continue;
                        }
                        final var aPass = ls.contains(a) && rs.contains(a);
                        final var bPass = ls.contains(b) && rs.contains(b);
                        if (aPass || bPass || ls.contains(a) == ls.contains(b)) {
                            throw new IllegalStateException(def.id + ": channel " + c + " row " + row + ": "
                                    + plans.get(a).net().from() + " and " + plans.get(b).net().from());
                        }
                        if (ls.contains(a)) {
                            if (!users.contains(a) || !users.contains(b)) {
                                throw new IllegalStateException(def.id + ": channel " + c + " row " + row
                                        + " needs tracks: " + plans.get(a).net().from() + " / "
                                        + plans.get(b).net().from());
                            }
                            before.get(b).add(a); // a left of b
                        }
                    }
                }
            }
            final var channel = c;
            // topological order, ties by the smallest row
            final var order = new ArrayList<Integer>();
            final var remaining = new TreeSet<Integer>(Comparator.comparingInt((Integer u) -> plans.get(u).rows()
                    .get(channel).first()).thenComparingInt(u -> u));
            remaining.addAll(users);
            while (!remaining.isEmpty()) {
                final var next = remaining.stream().filter(u -> order.containsAll(before.get(u))).findFirst();
                if (next.isEmpty()) {
                    throw new IllegalStateException(def.id + ": cycle in channel " + c);
                }
                order.add(next.get());
                remaining.remove(next.get());
            }
            // fewer crossings: swap neighbours while it helps and the constraints allow it
            final var leftRows = new HashMap<Integer, Set<Integer>>();
            final var rightRows = new HashMap<Integer, Set<Integer>>();
            left.getOrDefault(c, Map.of()).forEach((row, ns) -> ns.forEach(n -> leftRows.computeIfAbsent(n, _ -> new HashSet<>()).add(row)));
            right.getOrDefault(c, Map.of()).forEach((row, ns) -> ns.forEach(n -> rightRows.computeIfAbsent(n, _ -> new HashSet<>()).add(row)));
            final java.util.function.ToIntFunction<List<Integer>> total = o -> {
                var sum = 0;
                for (var i = 0; i < o.size(); i++) {
                    for (var k = i + 1; k < o.size(); k++) {
                        final int a = o.get(i);
                        final int b = o.get(k);
                        sum += crossings(plans.get(a).rows().get(channel), plans.get(b).rows().get(channel),
                                leftRows.getOrDefault(b, Set.of()), rightRows.getOrDefault(a, Set.of()));
                    }
                }
                return sum;
            };
            final java.util.function.Predicate<List<Integer>> allowed = o -> {
                for (var i = 0; i < o.size(); i++) {
                    if (!o.subList(0, i).containsAll(before.get(o.get(i)))) {
                        return false;
                    }
                }
                return true;
            };
            var best = total.applyAsInt(order);
            var improved = true;
            while (improved && best > 0) {
                improved = false;
                for (var from = 0; from < order.size() && !improved; from++) {
                    for (var to = 0; to < order.size() && !improved; to++) {
                        final var candidate = new ArrayList<>(order);
                        candidate.add(to, candidate.remove(from));
                        if (allowed.test(candidate) && total.applyAsInt(candidate) < best) {
                            order.clear();
                            order.addAll(candidate);
                            best = total.applyAsInt(order);
                            improved = true;
                        }
                    }
                }
            }
            tracks.put(c, order);
        }
        // column positions
        final var colX = new int[columns];
        for (var c = 0; c + 1 < columns; c++) {
            final var n = tracks.getOrDefault(c, List.of()).size();
            colX[c + 1] = colX[c] + colWidth[c] + 2 + n + 1;
        }
        final java.util.function.BiFunction<Integer, Integer, Integer> trackX = (c, n) -> colX[c] + colWidth[c] + 2
                + tracks.get(c).indexOf(n);
        // geometry per net: segments
        final var components = new ArrayList<Component>();
        for (final var p : def.parts) {
            components.add(p.component(colX[p.col()]));
        }
        final var junctions = new ArrayList<Junction>();
        final var wires = new ArrayList<Wire>();
        for (var n = 0; n < plans.size(); n++) {
            final var plan = plans.get(n);
            final var srcPad = padPoint(plan.src(), colX);
            final var terminals = new HashMap<P, String>();
            terminals.put(srcPad, plan.net().from());
            for (final var r : plan.routes()) {
                terminals.put(padPoint(r.pad(), colX), r.pad().part().id() + "." + r.pad().pad().pin());
            }
            final var edges = new HashSet<List<P>>();
            if (plan.straight()) {
                edge(edges, srcPad, padPoint(plan.routes().getFirst().pad(), colX));
            } else {
                // source row
                final var onSrcRow = new TreeSet<Integer>();
                onSrcRow.add(srcPad.x());
                for (final var e : plan.rows().entrySet()) {
                    if (e.getValue().contains(plan.srcRow())) {
                        onSrcRow.add(trackX.apply(e.getKey(), n));
                    }
                }
                line(edges, onSrcRow, plan.srcRow(), true);
                // buses
                for (final var e : plan.rows().entrySet()) {
                    final var x = trackX.apply(e.getKey(), n);
                    line(edges, e.getValue(), x, false);
                }
                // sinks
                for (final var r : plan.routes()) {
                    edge(edges, new P(trackX.apply(r.channel(), n), r.row()), padPoint(r.pad(), colX));
                }
                // lane
                if (plan.lane() >= 0) {
                    final var onLane = new TreeSet<Integer>();
                    for (final var e : plan.rows().entrySet()) {
                        if (e.getValue().contains(plan.lane())) {
                            onLane.add(trackX.apply(e.getKey(), n));
                        }
                    }
                    line(edges, onLane, plan.lane(), true);
                }
            }
            toWires(def.id, edges, terminals, junctions, wires);
        }
        return new Circuit(def.id, def.name, components, junctions, wires);
    }

    /// Counts the crossings of two tracks in a channel, `a` left of `b`: the rows that reach `b` from the left cross
    /// the vertical of `a`, the rows that leave `a` to the right cross the vertical of `b`.
    static int crossings(final SortedSet<Integer> spanA, final SortedSet<Integer> spanB, final Set<Integer> leftOfB,
            final Set<Integer> rightOfA) {
        var count = 0;
        for (final var r : leftOfB) {
            if (r > spanA.first() && r < spanA.last()) {
                count++;
            }
        }
        for (final var r : rightOfA) {
            if (r > spanB.first() && r < spanB.last()) {
                count++;
            }
        }
        return count;
    }

    static void add(final Map<Integer, Map<Integer, Set<Integer>>> map, final int c, final int row, final int n) {
        map.computeIfAbsent(c, _ -> new HashMap<>()).computeIfAbsent(row, _ -> new HashSet<>()).add(n);
    }

    static void line(final Set<List<P>> edges, final SortedSet<Integer> coords, final int fixed,
            final boolean horizontal) {
        Integer previous = null;
        for (final var c : coords) {
            if (previous != null) {
                edge(edges, horizontal ? new P(previous, fixed) : new P(fixed, previous),
                        horizontal ? new P(c, fixed) : new P(fixed, c));
            }
            previous = c;
        }
    }

    static void edge(final Set<List<P>> edges, final P a, final P b) {
        if (!a.equals(b)) {
            edges.add(a.x() < b.x() || a.x() == b.x() && a.y() < b.y() ? List.of(a, b) : List.of(b, a));
        }
    }

    static P padPoint(final Pad pad, final int[] colX) {
        return new P(colX[pad.part().col()] + pad.pad().x(), pad.part().y() + pad.pad().y());
    }

    static Pad pad(final Map<String, Part> byId, final String end) {
        final var dot = end.indexOf('.');
        final var part = byId.get(end.substring(0, dot));
        if (part == null) {
            throw new IllegalArgumentException("No part " + end);
        }
        final var pin = end.substring(dot + 1);
        final var fp = footprint(part.component(0));
        return new Pad(part, fp.pad(pin).orElseThrow(() -> new IllegalArgumentException("No pin " + end)));
    }

    /// Splits the edges of a net into wires between pads and junctions.
    static void toWires(final String id, final Set<List<P>> edges, final Map<P, String> terminals,
            final List<Junction> junctions, final List<Wire> wires) {
        final var adjacent = new HashMap<P, List<P>>();
        for (final var e : edges) {
            adjacent.computeIfAbsent(e.get(0), _ -> new ArrayList<>()).add(e.get(1));
            adjacent.computeIfAbsent(e.get(1), _ -> new ArrayList<>()).add(e.get(0));
        }
        final var names = new HashMap<P, String>(terminals);
        for (final var e : adjacent.entrySet()) {
            if (!names.containsKey(e.getKey()) && e.getValue().size() >= 3) {
                final var jid = "j" + (junctions.size() + 1);
                junctions.add(new Junction(jid, e.getKey().x(), e.getKey().y()));
                names.put(e.getKey(), jid);
            }
            if (!names.containsKey(e.getKey()) && e.getValue().size() == 1) {
                throw new IllegalStateException(id + ": dangling end at " + e.getKey());
            }
        }
        final var used = new HashSet<List<P>>();
        // walk from terminals in a stable order: source first
        final var starts = new ArrayList<P>(names.keySet());
        starts.sort(Comparator.comparingInt(P::x).thenComparingInt(P::y));
        for (final var start : starts) {
            for (final var first : adjacent.getOrDefault(start, List.of())) {
                if (used.contains(key(start, first))) {
                    continue;
                }
                final var corners = new ArrayList<P>();
                var previous = start;
                var current = first;
                used.add(key(previous, current));
                while (!names.containsKey(current)) {
                    final var p = previous;
                    final var next = adjacent.get(current).stream().filter(q -> !q.equals(p)).findFirst()
                            .orElseThrow();
                    // a point on a straight line is no corner
                    if (!(previous.x() == next.x() || previous.y() == next.y())) {
                        corners.add(current);
                    }
                    previous = current;
                    current = next;
                    used.add(key(previous, current));
                }
                wires.add(new Wire(Endpoint.parse(names.get(start)), Endpoint.parse(names.get(current)),
                        corners.stream().map(c -> new Point(c.x(), c.y())).toList()));
            }
        }
    }

    static List<P> key(final P a, final P b) {
        return a.x() < b.x() || a.x() == b.x() && a.y() < b.y() ? List.of(a, b) : List.of(b, a);
    }

    // ---- circuits ----

    static List<Def> library() {
        final var all = new ArrayList<Def>();
        all.add(new Def("half-adder", "Half adder")
                .in("a", "A", 0, 0).in("b", "B", 0, 4)
                .part("u1", "xor", 1, 0).part("u2", "and", 1, 6)
                .out("s", "S", 2, 1).out("c", "C", 2, 7)
                .net("a.Y", "u1.A", "u2.A").net("b.Y", "u1.B", "u2.B").net("u1.Y", "s.A").net("u2.Y", "c.A"));
        all.add(new Def("full-adder", "Full adder")
                .in("a", "A", 0, 0).in("b", "B", 0, 4)
                .part("x1", "lib:half-adder", 1, 0).in("ci", "Ci", 1, 8)
                .part("x2", "lib:half-adder", 2, 4)
                .part("u1", "or", 3, 6).out("s", "S", 3, 2)
                .out("co", "Co", 4, 7)
                .net("a.Y", "x1.A").net("b.Y", "x1.B").net("x1.S", "x2.A").net("ci.Y", "x2.B")
                .net("x2.S", "s.A").net("x2.C", "u1.A").net("x1.C", "u1.B").net("u1.Y", "co.A"));
        final var adder = new Def("adder-4bit", "4-bit adder");
        for (var k = 0; k < 4; k++) {
            adder.in("a" + k, "A" + k, 0, 3 * k);
            adder.in("b" + k, "B" + k, 0, 12 + 3 * k);
            adder.part("x" + (k + 1), "lib:full-adder", 1, 8 * k);
            adder.out("s" + k, "S" + k, 2, 8 * k + 1);
            adder.net("a" + k + ".Y", "x" + (k + 1) + ".A");
            adder.net("b" + k + ".Y", "x" + (k + 1) + ".B");
            adder.net("x" + (k + 1) + ".S", "s" + k + ".A");
            if (k < 3) {
                adder.net("x" + (k + 1) + ".Co", "~x" + (k + 2) + ".Ci");
            }
        }
        adder.in("ci", "Ci", 0, 27).out("co", "Co", 2, 28).net("ci.Y", "x1.Ci").net("x4.Co", "co.A");
        all.add(adder);
        all.add(new Def("mux-2", "2-to-1 multiplexer")
                .in("s", "S", 0, 12)
                .in("a", "A", 1, 0).in("b", "B", 1, 6).part("u1", "not", 1, 14)
                .part("u2", "and", 2, 0).part("u3", "and", 2, 6)
                .part("u4", "or", 3, 3)
                .out("y", "Y", 4, 4)
                .net("s.Y", "u1.A", "u3.B").net("a.Y", "u2.A").net("b.Y", "u3.A").net("u1.Y", "u2.B")
                .net("u2.Y", "u4.A").net("u3.Y", "u4.B").net("u4.Y", "y.A"));
        all.add(new Def("decoder-2to4", "2-to-4 decoder")
                .in("a0", "A0", 0, 0).in("a1", "A1", 0, 4)
                .part("u1", "not", 1, 8).part("u2", "not", 1, 14)
                .part("u3", "and", 2, 0).part("u4", "and", 2, 6).part("u5", "and", 2, 12).part("u6", "and", 2, 18)
                .out("y0", "Y0", 3, 1).out("y1", "Y1", 3, 7).out("y2", "Y2", 3, 13).out("y3", "Y3", 3, 19)
                .net("a0.Y", "u1.A", "u4.B", "u6.B").net("a1.Y", "u2.A", "u5.A", "u6.A")
                .net("u1.Y", "u3.B", "u5.B").net("u2.Y", "u3.A", "u4.A")
                .net("u3.Y", "y0.A").net("u4.Y", "y1.A").net("u5.Y", "y2.A").net("u6.Y", "y3.A"));
        // Yk is the AND of every address bit or its inverse, after the bits of k: A2 on input A, A0 on input C
        final var decoder = new Def("decoder-3to8", "3-to-8 decoder");
        final var direct = new ArrayList<List<String>>();
        final var inverted = new ArrayList<List<String>>();
        for (var i = 0; i < 3; i++) {
            decoder.in("a" + i, "A" + i, 0, 4 * i).part("n" + i, "not", 1, 12 + 6 * i);
            direct.add(new ArrayList<>(List.of("n" + i + ".A")));
            inverted.add(new ArrayList<>());
        }
        for (var k = 0; k < 8; k++) {
            decoder.part("u" + k, "and", 2, 8 * k, "inputs", "3").out("y" + k, "Y" + k, 3, 8 * k + 2)
                    .net("u" + k + ".Y", "y" + k + ".A");
            for (var i = 0; i < 3; i++) {
                ((k >> i & 1) == 1 ? direct : inverted).get(i).add("u" + k + "." + "CBA".charAt(i));
            }
        }
        for (var i = 0; i < 3; i++) {
            decoder.net("a" + i + ".Y", direct.get(i).toArray(String[]::new))
                    .net("n" + i + ".Y", inverted.get(i).toArray(String[]::new));
        }
        all.add(decoder);
        all.add(new Def("rs-latch-nor", "RS latch (NOR)")
                .in("s", "S", 0, 0).in("r", "R", 0, 4)
                .part("u1", "nor", 1, 0).part("u2", "nor", 1, 8)
                .out("q", "Q", 2, 1).out("nq", "nQ", 2, 9)
                .net("r.Y", "u1.B").net("s.Y", "u2.A").net("u1.Y", "q.A", "~u2.B").net("u2.Y", "nq.A", "~u1.A"));
        all.add(new Def("rs-latch-nand", "RS latch (NAND)")
                .in("ns", "nS", 0, 0).in("nr", "nR", 0, 10)
                .part("u1", "nand", 1, 0).part("u2", "nand", 1, 8)
                .out("q", "Q", 2, 1).out("nq", "nQ", 2, 9)
                .net("ns.Y", "u1.A").net("nr.Y", "u2.B").net("u1.Y", "q.A", "~u2.A")
                .net("u2.Y", "nq.A", "~u1.B"));
        all.add(new Def("d-latch", "D latch")
                .in("d", "D", 0, 0).in("e", "E", 0, 4)
                .part("u1", "not", 1, 8)
                .part("u2", "nand", 2, 0).part("u3", "nand", 2, 8)
                .part("u4", "nand", 3, 0).part("u5", "nand", 3, 8)
                .out("q", "Q", 4, 1).out("nq", "nQ", 4, 9)
                .net("d.Y", "u1.A", "u2.A").net("e.Y", "u2.B", "u3.B").net("u1.Y", "u3.A")
                .net("u2.Y", "u4.A").net("u3.Y", "u5.B")
                .net("u4.Y", "q.A", "~u5.A").net("u5.Y", "nq.A", "~u4.B"));
        all.add(new Def("d-flipflop", "D flip-flop")
                .in("d", "D", 0, 0).in("c", "C", 0, 4).in("r", "R", 0, 8)
                .part("u1", "not", 1, 12).part("u2", "not", 1, 18).part("u3", "not", 1, 24)
                .part("u4", "nand", 2, 0, "inputs", "3").part("u5", "nand", 2, 8)
                .part("u6", "nand", 3, 0).part("u7", "nand", 3, 8, "inputs", "3")
                .part("u8", "nand", 4, 0, "inputs", "3").part("u9", "nand", 4, 8)
                .part("u10", "nand", 5, 0).part("u11", "nand", 5, 8, "inputs", "3")
                .out("q", "Q", 6, 1).out("nq", "nQ", 6, 10)
                .net("d.Y", "u1.A", "u4.A").net("c.Y", "u2.A", "~u8.B", "~u9.B").net("r.Y", "u3.A")
                .net("u1.Y", "u5.A").net("u2.Y", "u4.B", "u5.B").net("u3.Y", "u4.C", "u7.C", "u8.C", "u11.C")
                .net("u4.Y", "u6.A").net("u5.Y", "u7.B")
                .net("u6.Y", "u8.A", "~u7.A").net("u7.Y", "u9.A", "~u6.B")
                .net("u8.Y", "u10.A").net("u9.Y", "u11.B")
                .net("u10.Y", "q.A", "~u11.A").net("u11.Y", "nq.A", "~u10.B"));
        all.add(new Def("t-flipflop", "T flip-flop")
                .in("t", "T", 0, 0).in("c", "C", 0, 4).in("r", "R", 0, 12)
                .part("u1", "xor", 1, 0).part("u2", "not", 1, 6)
                .part("x1", "lib:d-flipflop", 2, 0)
                .out("q", "Q", 3, 1).out("nq", "nQ", 3, 5)
                .net("t.Y", "u1.A").net("c.Y", "u2.A").net("r.Y", "x1.R").net("u1.Y", "x1.D").net("u2.Y", "x1.C")
                .net("x1.Q", "q.A", "~u1.B").net("x1.nQ", "nq.A"));
        final var counter = new Def("counter-4bit", "4-bit counter")
                .in("c", "C", 0, 0).in("r", "R", 0, 8).part("k1", "constant", 0, 12, "value", "1");
        for (var k = 0; k < 4; k++) {
            counter.part("x" + (k + 1), "lib:t-flipflop", k + 1, 0);
            counter.out("q" + k, "Q" + k, k + 2, 16 + 3 * k);
            counter.net("x" + (k + 1) + ".Q", k < 3 ? new String[] {"q" + k + ".A", "x" + (k + 2) + ".C"}
                    : new String[] {"q" + k + ".A"});
        }
        counter.net("c.Y", "x1.C").net("r.Y", "x1.R", "x2.R", "x3.R", "x4.R")
                .net("k1.Y", "x1.T", "x2.T", "x3.T", "x4.T");
        all.add(counter);
        all.add(new Def("decade-counter", "Decade counter")
                .in("c", "C", 0, 2).in("r", "R", 0, 10)
                .part("u2", "or", 1, 10)
                .part("x1", "lib:counter-4bit", 2, 0)
                .part("u1", "and", 3, 10)
                .out("q0", "Q0", 4, 0).out("q1", "Q1", 4, 3).out("q2", "Q2", 4, 6).out("q3", "Q3", 4, 9)
                .net("c.Y", "x1.C").net("r.Y", "u2.A").net("u2.Y", "x1.R")
                .net("x1.Q0", "q0.A").net("x1.Q1", "q1.A", "u1.A").net("x1.Q2", "q2.A")
                .net("x1.Q3", "q3.A", "u1.B").net("u1.Y", "~u2.B"));
        final var bcd = new Def("bcd-to-7seg", "BCD to 7-segment decoder")
                .in("a", "A", 0, 0).in("b", "B", 0, 4).in("c", "C", 0, 8).in("d", "D", 0, 12)
                .part("na", "not", 1, 16).part("nb", "not", 1, 22).part("nc", "not", 1, 28)
                .part("p1", "and", 2, 32).part("p2", "and", 2, 38).part("p3", "and", 2, 44).part("p4", "and", 2, 50)
                .part("p5", "and", 2, 56).part("p6", "and", 2, 62).part("p7", "and", 2, 68, "inputs", "3")
                .part("p8", "and", 2, 76).part("p9", "and", 2, 82).part("o1", "or", 2, 88)
                .part("sa", "or", 3, 0, "inputs", "4").part("sb", "or", 3, 14, "inputs", "3")
                .part("sc", "or", 3, 22, "inputs", "3").part("se", "or", 3, 30)
                .part("sf", "or", 3, 36, "inputs", "4").part("sg", "or", 3, 46, "inputs", "4")
                .part("v", "nand", 3, 56)
                .part("sd", "or", 4, 62, "inputs", "4")
                .part("ba", "and", 5, 3).part("bb", "and", 5, 16).part("bc", "and", 5, 24).part("be", "and", 5, 31)
                .part("bf", "and", 5, 39).part("bg", "and", 5, 49).part("bd", "and", 5, 65)
                .out("oa", "a", 6, 4).out("ob", "b", 6, 17).out("oc", "c", 6, 25).out("od", "d", 6, 28)
                .out("oe", "e", 6, 32).out("of", "f", 6, 40).out("og", "g", 6, 50)
                .net("a.Y", "na.A", "p1.B", "p4.B", "p7.C", "sc.C")
                .net("b.Y", "nb.A", "p4.A", "p5.A", "p6.B", "o1.A", "sa.B")
                .net("c.Y", "nc.A", "p1.A", "p7.A", "p8.A", "p9.A", "o1.B", "sc.A")
                .net("d.Y", "sa.A", "sf.A", "sg.A", "v.A", "sd.A")
                .net("na.Y", "p2.B", "p3.B", "p5.B", "p9.B")
                .net("nb.Y", "p3.A", "p7.B", "p8.B", "sc.B")
                .net("nc.Y", "p2.A", "p6.A", "sb.A")
                .net("p1.Y", "sa.C").net("p2.Y", "sa.D", "se.A").net("p3.Y", "sb.B", "sf.D").net("p4.Y", "sb.C")
                .net("p5.Y", "se.B", "sg.D").net("p6.Y", "sg.B", "sd.B").net("p7.Y", "sd.C")
                .net("p8.Y", "sf.B", "sg.C").net("p9.Y", "sf.C").net("o1.Y", "v.B")
                .net("sa.Y", "ba.A").net("sb.Y", "bb.A").net("sc.Y", "bc.A").net("se.Y", "sd.D", "be.A")
                .net("sf.Y", "bf.A").net("sg.Y", "bg.A").net("sd.Y", "bd.A")
                .net("v.Y", "ba.B", "bb.B", "bc.B", "bd.B", "be.B", "bf.B", "bg.B")
                .net("ba.Y", "oa.A").net("bb.Y", "ob.A").net("bc.Y", "oc.A").net("bd.Y", "od.A")
                .net("be.Y", "oe.A").net("bf.Y", "of.A").net("bg.Y", "og.A");
        all.add(bcd);
        // T flip-flops on a common clock: a stage toggles when all lower stages are 1 and the counter is enabled
        all.add(new Def("counter-3bit-sync", "3-bit synchronous counter")
                .in("c", "C", 0, 0).in("e", "E", 0, 8).in("r", "R", 0, 16)
                .part("a1", "and", 1, 10).part("a2", "and", 1, 18, "inputs", "3")
                .part("x1", "lib:t-flipflop", 2, 0).part("x2", "lib:t-flipflop", 2, 8)
                .part("x3", "lib:t-flipflop", 2, 16)
                .out("q0", "Q0", 3, 1).out("q1", "Q1", 3, 9).out("q2", "Q2", 3, 17)
                .net("e.Y", "~x1.T", "a1.A", "a2.A").net("c.Y", "~x1.C", "~x2.C", "~x3.C")
                .net("r.Y", "~x1.R", "~x2.R", "~x3.R")
                .net("a1.Y", "x2.T").net("a2.Y", "x3.T")
                .net("x1.Q", "q0.A", "~a1.B", "~a2.B").net("x2.Q", "q1.A", "~a2.C").net("x3.Q", "q2.A"));
        final var register = new Def("register-5", "5-bit register")
                .in("c", "C", 0, 40).in("r", "R", 0, 44);
        for (var k = 0; k < 5; k++) {
            register.in("d" + k, "D" + k, 0, 8 * k);
            register.part("x" + (k + 1), "lib:d-flipflop", 1, 8 * k);
            register.out("q" + k, "Q" + k, 2, 8 * k + 1);
            register.net("d" + k + ".Y", "x" + (k + 1) + ".D").net("x" + (k + 1) + ".Q", "q" + k + ".A");
        }
        register.net("c.Y", "x1.C", "x2.C", "x3.C", "x4.C", "x5.C")
                .net("r.Y", "x1.R", "x2.R", "x3.R", "x4.R", "x5.R");
        all.add(register);
        // every input passes two inverters; those of Q2 are 2 ns slower, so that the state can pass 000 from 011 to
        // 100 even with a synchronous counter
        all.add(new Def("traffic-light-decoder", "Traffic light decoder")
                .in("i0", "Q0", 0, 0).in("i1", "Q1", 0, 6).in("i2", "Q2", 0, 12)
                .part("n0", "not", 1, 0).part("n1", "not", 1, 6).part("n2", "not", 1, 12, "delay", "3")
                .part("p0", "not", 2, 16).part("p1", "not", 2, 22).part("p2", "not", 2, 28)
                .part("s0", "and", 3, 0, "inputs", "3").part("s7", "and", 3, 8, "inputs", "3")
                .part("s1", "and", 3, 16, "inputs", "3").part("s6", "and", 3, 24, "inputs", "3")
                .part("s3", "and", 3, 32, "inputs", "3").part("s4", "and", 3, 40, "inputs", "3")
                .part("r1", "nor", 4, 0, "inputs", "3").part("y1", "or", 4, 8).part("g1", "or", 4, 14)
                .part("r2", "nor", 4, 26).part("g2", "or", 4, 32)
                .out("or1", "R1", 5, 1).out("oy1", "Y1", 5, 9).out("og1", "G1", 5, 15).out("or2", "R2", 5, 27)
                .out("og2", "G2", 5, 33).out("oz", "Z", 5, 41).out("ot", "T", 5, 44)
                .net("i0.Y", "n0.A").net("i1.Y", "n1.A").net("i2.Y", "n2.A")
                .net("n0.Y", "p0.A", "s0.C", "s6.C", "s4.C").net("n1.Y", "p1.A", "s0.B", "s1.B", "s4.B")
                .net("n2.Y", "p2.A", "s0.A", "s1.A", "s3.A")
                .net("p0.Y", "s7.C", "s1.C", "s3.C").net("p1.Y", "s7.B", "s6.B", "s3.B")
                .net("p2.Y", "s7.A", "s6.A", "s4.A")
                .net("s0.Y", "g1.A", "r1.A", "~oz.A").net("s7.Y", "g1.B", "r1.C").net("s1.Y", "y1.A", "r1.B")
                .net("s6.Y", "y1.B").net("s3.Y", "g2.A", "r2.A", "~ot.A").net("s4.Y", "g2.B", "r2.B")
                .net("g1.Y", "og1.A").net("y1.Y", "oy1.A").net("r1.Y", "or1.A").net("g2.Y", "og2.A")
                .net("r2.Y", "or2.A"));
        return all;
    }

    static List<Def> examples() {
        final var all = new ArrayList<Def>();
        all.add(new Def("counter-with-display", "Counter with display")
                .part("y1", "clock", 0, 4, "frequency", "2").part("k1", "constant", 0, 10)
                .part("x1", "lib:decade-counter", 1, 3)
                .part("x2", "lib:bcd-to-7seg", 3, 0).part("k2", "constant", 3, 16)
                .part("ds1", "seven-segment", 4, 3)
                .part("tp1", "probe", 2, 16, "name", "C")
                .part("tp2", "probe", 2, 19, "name", "Q0", "group", "count", "bit", "0")
                .part("tp3", "probe", 2, 22, "name", "Q1", "group", "count", "bit", "1")
                .part("tp4", "probe", 2, 25, "name", "Q2", "group", "count", "bit", "2")
                .part("tp5", "probe", 2, 28, "name", "Q3", "group", "count", "bit", "3")
                .net("y1.Y", "x1.C", "~tp1.A").net("k1.Y", "x1.R")
                .net("x1.Q0", "x2.A", "tp2.A").net("x1.Q1", "x2.B", "tp3.A").net("x1.Q2", "x2.C", "tp4.A")
                .net("x1.Q3", "x2.D", "tp5.A")
                .net("x2.a", "ds1.a").net("x2.b", "ds1.b").net("x2.c", "ds1.c").net("x2.d", "ds1.d")
                .net("x2.e", "ds1.e").net("x2.f", "ds1.f").net("x2.g", "ds1.g").net("k2.Y", "ds1.dp"));
        all.add(new Def("nor-latch", "NOR latch")
                .part("t1", "note", 0, 0, "text", "Reset").part("sw1", "switch", 0, 3)
                .part("t2", "note", 0, 8, "text", "Set").part("sw2", "switch", 0, 11)
                .part("u1", "nor", 1, 3).part("u2", "nor", 1, 9)
                .part("d1", "led", 2, 4).part("d2", "led", 2, 10, "color", "green")
                .net("sw1.Y", "u1.A").net("sw2.Y", "u2.B")
                .net("u1.Y", "d1.A", "~u2.A").net("u2.Y", "d2.A", "~u1.B"));
        all.add(new Def("xor-from-nand", "XOR from four NAND")
                .part("t1", "note", 0, 0, "text", "A").part("sw1", "switch", 0, 3)
                .part("t2", "note", 0, 8, "text", "B").part("sw2", "switch", 0, 11)
                .part("u1", "nand", 1, 6).part("u2", "nand", 2, 3).part("u3", "nand", 2, 9)
                .part("u4", "nand", 3, 6).part("u5", "xor", 1, 15)
                .part("t3", "note", 4, 4, "text", "4 NAND").part("d1", "led", 4, 7)
                .part("t4", "note", 4, 13, "text", "XOR").part("d2", "led", 4, 16, "color", "green")
                .net("sw1.Y", "u1.A", "u2.A", "u5.A").net("sw2.Y", "u1.B", "u3.B", "u5.B")
                .net("u1.Y", "u2.B", "u3.A").net("u2.Y", "u4.A").net("u3.Y", "u4.B")
                .net("u4.Y", "d1.A").net("u5.Y", "d2.A"));
        final var adder = new Def("adder-with-switches", "4-bit adder with switches and LEDs");
        final String[] inputs = {"A0", "A1", "A2", "A3", "B0", "B1", "B2", "B3"};
        for (var i = 0; i < 8; i++) {
            adder.part("sw" + (i + 1), "switch", 0, 3 * i);
            adder.net("sw" + (i + 1) + ".Y", "x1." + inputs[i]);
        }
        adder.part("k1", "constant", 0, 24).net("k1.Y", "x1.Ci");
        adder.part("x1", "lib:adder-4bit", 1, 0);
        final String[] outputs = {"S0", "S1", "S2", "S3", "Co"};
        for (var i = 0; i < 5; i++) {
            adder.part("d" + (i + 1), "led", 2, 2 + 3 * i, "color", i < 4 ? "red" : "yellow");
            adder.net("x1." + outputs[i], "d" + (i + 1) + ".A");
        }
        all.add(adder);
        all.add(adderSubtractor());
        all.add(hexDisplay());
        all.add(hexDisplayRom());
        all.add(shiftRegister());
        all.add(trafficLight());
        all.add(dice());
        all.add(staircaseLight());
        all.add(combinationLock());
        all.add(glitch("glitch-ripple", "Glitch 1: ripple counter", false, false));
        all.add(glitch("glitch-synchronous", "Glitch 2: synchronous counter", true, false));
        all.add(glitch("glitch-register", "Glitch 3: output register", true, true));
        all.add(romMatrix());
        return all;
    }

    /// The segments a to g of the hexadecimal digits as sums of products; 1 is the lowest bit of the number, 4 the
    /// highest.
    static final String[] SEGMENTS = {
        "2 & 3 | 2 & !4 | 4 & !1 | !1 & !3 | 1 & 3 & !4 | 4 & !2 & !3",
        "!1 & !3 | !3 & !4 | 1 & 2 & !4 | 1 & 4 & !2 | !1 & !2 & !4",
        "1 & !2 | 1 & !4 | 3 & !4 | 4 & !3 | !2 & !4",
        "4 & !2 | 1 & 2 & !3 | 1 & 3 & !2 | 2 & 3 & !1 | !1 & !3 & !4",
        "2 & 4 | 3 & 4 | 2 & !1 | !1 & !3",
        "2 & 4 | 3 & !1 | 4 & !3 | !1 & !2 | 3 & !2 & !4",
        "1 & 4 | 2 & !1 | 2 & !3 | 4 & !3 | 3 & !2 & !4"};

    /// A hexadecimal digit on a 7-segment display, decoded with NOT and with AND and OR of two inputs only. Every
    /// segment is a block of its own: one AND per product, a second one behind it for the third factor, and a tree of
    /// ORs. The blocks of a to c stand on the left, those of d to g on the right.
    static Def hexDisplay() {
        final var def = new Def("hex-display", "Hexadecimal digit from NOT, AND and OR");
        final var literals = new LinkedHashMap<String, List<String>>();
        for (var bit = 1; bit <= 4; bit++) {
            final var y = 6 * (bit - 1);
            def.part("t" + bit, "note", 0, y + 1, "text", "Bit " + bit).part("sw" + bit, "switch", 0, y + 4)
                    .part("n" + bit, "not", 1, y + 6);
            literals.put(String.valueOf(bit), new ArrayList<>(List.of("n" + bit + ".A")));
            literals.put("!" + bit, new ArrayList<>());
        }
        record Term(String output, int row) {
        }
        // the rows above the blocks carry the inputs and their inverses to the right
        final var top = 30;
        var gate = 1;
        var y = top;
        for (var s = 0; s < SEGMENTS.length; s++) {
            final var segment = "abcdefg".charAt(s);
            final var right = s >= 3;
            final var col = right ? 7 : 2;
            if (s == 3) {
                y = top;
            }
            def.part("t" + segment, "note", col + 2, y, "text", "Segment " + segment);
            var terms = new ArrayList<Term>();
            for (final var product : SEGMENTS[s].split(" \\| ")) {
                final var factors = product.split(" & ");
                var id = "u" + gate++;
                def.part(id, "and", col, y);
                literals.get(factors[0]).add(id + ".A");
                literals.get(factors[1]).add(id + ".B");
                if (factors.length == 3) {
                    final var second = "u" + gate++;
                    def.part(second, "and", col + 1, y + 1).net(id + ".Y", second + ".A");
                    literals.get(factors[2]).add(second + ".B");
                    id = second;
                }
                terms.add(new Term(id + ".Y", y + factors.length));
                y += 6;
            }
            for (var level = col + 2; terms.size() > 1; level++) {
                final var sums = new ArrayList<Term>();
                for (var i = 0; i + 1 < terms.size(); i += 2) {
                    final var id = "u" + gate++;
                    final var row = (terms.get(i).row() + terms.get(i + 1).row()) / 2;
                    def.part(id, "or", level, row - 2)
                            .net(terms.get(i).output(), id + ".A").net(terms.get(i + 1).output(), id + ".B");
                    sums.add(new Term(id + ".Y", row));
                }
                if (terms.size() % 2 == 1) {
                    sums.add(terms.getLast());
                }
                terms = sums;
            }
            def.net(terms.getFirst().output(), (right ? "" : "~") + "ds1." + segment);
            y += 2;
        }
        def.part("k1", "constant", 11, 19).part("ds1", "seven-segment", 12, 12).net("k1.Y", "ds1.dp");
        for (var bit = 1; bit <= 4; bit++) {
            def.net("sw" + bit + ".Y", literals.get(String.valueOf(bit)).toArray(String[]::new))
                    .net("n" + bit + ".Y", literals.get("!" + bit).toArray(String[]::new));
        }
        return def;
    }

    /// The hexadecimal digits in a ROM: the word at the address of the number holds the segments, a in bit 0.
    static Def hexDisplayRom() {
        final int[] digits = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F, 0x77, 0x7C, 0x39, 0x5E, 0x79,
            0x71};
        var content = RomContent.EMPTY;
        for (var number = 0; number < digits.length; number++) {
            content = content.with(number, digits[number]);
        }
        final var def = new Def("hex-display-rom", "Hexadecimal digit from a ROM")
                .part("rom1", "rom", 1, 5, "address-bits", "4", "data-bits", "7", "delay", "10", "content",
                        content.format())
                .part("k1", "constant", 1, 21).part("ds1", "seven-segment", 2, 8).net("k1.Y", "ds1.dp");
        for (var bit = 1; bit <= 4; bit++) {
            def.part("t" + bit, "note", 0, 6 * (bit - 1), "text", "Bit " + bit)
                    .part("sw" + bit, "switch", 0, 6 * (bit - 1) + 3).net("sw" + bit + ".Y", "rom1.A" + (bit - 1));
        }
        for (var i = 0; i < 7; i++) {
            def.net("rom1.D" + i, "ds1." + "abcdefg".charAt(i));
        }
        return def;
    }

    /// A 4-bit adder that also subtracts: the switch inverts B and adds 1, the two's complement of B. When
    /// subtracting, Co is 1 if there is no borrow.
    static Def adderSubtractor() {
        final var def = new Def("adder-subtractor", "4-bit adder and subtractor");
        final var invert = new ArrayList<String>();
        for (var i = 0; i < 4; i++) {
            final var a = 6 * i;
            final var b = 27 + 6 * i;
            def.part("ta" + i, "note", 0, a, "text", "A" + i).part("sw" + (i + 1), "switch", 0, a + 3)
                    .part("tb" + i, "note", 0, b, "text", "B" + i).part("sw" + (i + 5), "switch", 0, b + 3)
                    .part("u" + (i + 1), "xor", 1, b + 3)
                    .net("sw" + (i + 1) + ".Y", "x1.A" + i).net("sw" + (i + 5) + ".Y", "u" + (i + 1) + ".A")
                    .net("u" + (i + 1) + ".Y", "x1.B" + i);
            invert.add("u" + (i + 1) + ".B");
        }
        invert.add("x1.Ci");
        def.part("tm", "note", 0, 51, "text", "Subtract").part("sw9", "switch", 0, 54)
                .net("sw9.Y", invert.toArray(String[]::new)).part("x1", "lib:adder-4bit", 2, 18);
        final String[] outputs = {"S0", "S1", "S2", "S3", "Co"};
        for (var i = 0; i < outputs.length; i++) {
            def.part("ts" + i, "note", 3, 12 + 6 * i, "text", outputs[i])
                    .part("d" + (i + 1), "led", 3, 15 + 6 * i, "color", i < 4 ? "red" : "yellow")
                    .net("x1." + outputs[i], "d" + (i + 1) + ".A");
        }
        return def;
    }

    /// A running light: D flip-flops in a chain on a common clock. The NOR puts in a 1 when the first four are 0, so
    /// that exactly one light is on, whatever the state at the start.
    static Def shiftRegister() {
        final var def = new Def("shift-register", "Running light with a shift register")
                .part("por1", "power-on-reset", 0, 0).part("y1", "clock", 0, 6, "frequency", "2")
                .part("u1", "nor", 6, 40, "inputs", "4").part("tp1", "probe", 6, 50, "name", "C");
        final var clock = new ArrayList<String>();
        final var reset = new ArrayList<String>();
        for (var k = 1; k <= 5; k++) {
            final var lane = k == 1 ? "" : "~";
            def.part("x" + k, "lib:d-flipflop", k, 8 * (k - 1)).part("d" + k, "led", 6, 8 * (k - 1) + 1)
                    .part("tp" + (k + 1), "probe", 6, 50 + 3 * k, "name", "Q" + k);
            clock.add(lane + "x" + k + ".C");
            reset.add(lane + "x" + k + ".R");
            final var to = new ArrayList<>(List.of("d" + k + ".A", "tp" + (k + 1) + ".A"));
            if (k < 5) {
                to.add("x" + (k + 1) + ".D");
                to.add("u1." + "ABCD".charAt(k - 1));
            }
            def.net("x" + k + ".Q", to.toArray(String[]::new));
        }
        clock.add("~tp1.A");
        return def.net("y1.Y", clock.toArray(String[]::new)).net("por1.Y", reset.toArray(String[]::new))
                .net("u1.Y", "~x1.D");
    }

    /// The pedestrian traffic light: the button sets the request latch, the controller counts while there is a
    /// request or the state is not 0, and an output register keeps glitches from the lights. The pedestrians green
    /// from the register resets the latch: the decoder output for state 3 glitches, and a pulse of a nanosecond would
    /// set the latch oscillating.
    static Def trafficLight() {
        return new Def("traffic-light", "Pedestrian traffic light")
                .part("bt1", "button", 0, 0).part("por1", "power-on-reset", 0, 6).part("y1", "clock", 0, 12)
                .part("o1", "or", 1, 4)
                .part("x1", "lib:rs-latch-nor", 2, 0)
                .part("n1", "not", 3, 6)
                .part("o2", "or", 4, 0)
                .part("x2", "lib:counter-3bit-sync", 5, 0)
                .part("x3", "lib:traffic-light-decoder", 6, 0)
                .part("tp1", "probe", 6, 50, "name", "C")
                .part("tp2", "probe", 6, 53, "name", "Q0", "group", "state", "bit", "0")
                .part("tp3", "probe", 6, 56, "name", "Q1", "group", "state", "bit", "1")
                .part("tp4", "probe", 6, 59, "name", "Q2", "group", "state", "bit", "2")
                .part("x4", "lib:register-5", 7, 0)
                .part("tp5", "probe", 7, 50, "name", "G1")
                .part("tl1", "traffic-light", 8, 0).part("tl2", "traffic-light", 8, 10, "lamps", "2")
                .net("bt1.Y", "x1.S").net("por1.Y", "o1.B", "~x2.R", "~x4.R")
                .net("y1.Y", "~x2.C", "~x4.C", "~tp1.A")
                .net("o1.Y", "x1.R").net("x1.Q", "o2.A").net("n1.Y", "o2.B").net("o2.Y", "x2.E")
                .net("x2.Q0", "x3.Q0", "tp2.A").net("x2.Q1", "x3.Q1", "tp3.A").net("x2.Q2", "x3.Q2", "tp4.A")
                .net("x3.R1", "x4.D0").net("x3.Y1", "x4.D1").net("x3.G1", "x4.D2", "tp5.A").net("x3.R2", "x4.D3")
                .net("x3.G2", "x4.D4").net("x3.Z", "~n1.A")
                .net("x4.Q0", "tl1.R").net("x4.Q1", "tl1.Y").net("x4.Q2", "tl1.G").net("x4.Q3", "tl2.R")
                .net("x4.Q4", "tl2.G", "~o1.A");
    }

    /// Electronic dice: while the button is pressed, a fast clock drives a Johnson counter. Its six states change one
    /// bit at a time, so that nothing glitches, and show 2, 1, 3, 5, 4 and 6: Q1 is the light in the center, Q3 one
    /// diagonal. The two ORs behind the AND lengthen every pulse by a tick: the button can cut one down to a single
    /// tick, which would set the flip-flops oscillating. The lights stand as on the face of a die.
    static Def dice() {
        return new Def("dice", "Electronic dice")
                .part("por1", "power-on-reset", 0, 27)
                .part("t1", "note", 0, 30, "text", "Roll").part("bt1", "button", 0, 33)
                .part("y1", "clock", 0, 37, "frequency", "100")
                .part("u1", "and", 1, 33).part("u4", "or", 2, 37).part("u5", "or", 3, 33)
                .part("x1", "lib:d-flipflop", 4, 4).part("x2", "lib:d-flipflop", 5, 12)
                .part("x3", "lib:d-flipflop", 6, 20)
                .part("u2", "or", 7, 9).part("u3", "and", 7, 15)
                .part("t2", "note", 8, 2, "text", "Number")
                .part("d1", "led", 8, 7).part("d2", "led", 8, 13).part("d3", "led", 8, 19)
                .part("d4", "led", 9, 13)
                .part("d5", "led", 10, 7).part("d6", "led", 10, 13).part("d7", "led", 10, 19)
                .net("bt1.Y", "u1.A").net("y1.Y", "u1.B")
                .net("u1.Y", "u4.A", "u4.B", "u5.A").net("u4.Y", "u5.B")
                .net("u5.Y", "x1.C", "x2.C", "x3.C").net("por1.Y", "x1.R", "x2.R", "x3.R")
                .net("x1.Q", "x2.D", "d4.A").net("x1.nQ", "u2.A").net("x2.Q", "x3.D", "u2.B").net("x2.nQ", "u3.A")
                .net("x3.Q", "u3.B", "d3.A", "d5.A").net("x3.nQ", "~x1.D")
                .net("u2.Y", "d1.A", "d7.A").net("u3.Y", "d2.A", "d6.A");
    }

    /// The light of a staircase: a button on either floor sets the latch and holds the counter at 0; the counter
    /// resets the latch after 8 clock cycles.
    static Def staircaseLight() {
        final var def = new Def("staircase-light", "Staircase light")
                .part("t1", "note", 0, 0, "text", "Floor 1").part("bt1", "button", 0, 3)
                .part("t2", "note", 0, 7, "text", "Floor 2").part("bt2", "button", 0, 10)
                .part("por1", "power-on-reset", 0, 16).part("y1", "clock", 0, 22)
                .part("u1", "or", 1, 5).part("u2", "or", 1, 14)
                .part("x1", "lib:rs-latch-nor", 2, 6)
                .part("u3", "or", 3, 10)
                .part("x2", "lib:counter-4bit", 4, 10)
                .part("d1", "led", 5, 3, "color", "yellow").part("d2", "led", 5, 8, "color", "yellow")
                .part("tp1", "probe", 5, 14, "name", "Button").part("tp2", "probe", 5, 17, "name", "Light")
                .net("bt1.Y", "u1.A").net("bt2.Y", "u1.B").net("por1.Y", "u2.B").net("y1.Y", "x2.C")
                .net("u1.Y", "x1.S", "~u3.A", "~tp1.A").net("u2.Y", "x1.R")
                .net("x1.Q", "d1.A", "d2.A", "tp2.A").net("x1.nQ", "u3.B").net("u3.Y", "x2.R");
        for (var i = 0; i < 4; i++) {
            final var probe = "tp" + (i + 3);
            def.part(probe, "probe", 5, 20 + 3 * i, "name", "Q" + i, "group", "time", "bit", String.valueOf(i));
            if (i < 3) {
                def.net("x2.Q" + i, probe + ".A");
            } else {
                def.net("x2.Q" + i, probe + ".A", "~u2.A");
            }
        }
        return def;
    }

    /// A lock that opens with the buttons 2, 4 and 1 in this order. Every press clocks all flip-flops: each takes over
    /// the step before it if the right button is pressed, so that a wrong one clears the progress. A latch per button
    /// keeps even a short press until the clock has come, which the OR delays until the inputs of the flip-flops have
    /// settled; once the button is released, the AND clears the latches.
    static Def combinationLock() {
        final var def = new Def("combination-lock", "Combination lock");
        final var clear = new ArrayList<String>();
        for (var i = 0; i < 4; i++) {
            final var button = "bt" + (i + 1);
            final var latch = "x" + (i + 4);
            def.part("t" + (i + 1), "note", 0, 6 * i, "text", String.valueOf(i + 1))
                    .part(button, "button", 0, 6 * i + 3).part(latch, "lib:rs-latch-nor", 1, 6 * i + 3)
                    .net(button + ".Y", latch + ".S", "u4." + "ABCD".charAt(i));
            clear.add("~" + latch + ".R");
        }
        return def.part("por1", "power-on-reset", 0, 27)
                .part("u4", "nor", 1, 41, "inputs", "4")
                .part("u1", "or", 2, 31, "inputs", "4", "delay", "20")
                .part("x1", "lib:d-flipflop", 3, 9).part("u5", "and", 3, 42, "delay", "10")
                .part("d1", "led", 4, 6, "color", "yellow").part("u2", "and", 4, 10)
                .part("x2", "lib:d-flipflop", 5, 11)
                .part("d2", "led", 6, 7, "color", "yellow").part("u3", "and", 6, 12)
                .part("x3", "lib:d-flipflop", 7, 13)
                .part("t5", "note", 8, 0, "text", "Code: 2 4 1")
                .part("t6", "note", 8, 8, "text", "Open").part("d3", "led", 8, 11, "color", "green")
                .part("t7", "note", 8, 16, "text", "Locked").part("d4", "led", 8, 19)
                .net("x4.Q", "u1.A", "u3.B").net("x5.Q", "u1.B", "x1.D").net("x6.Q", "u1.C")
                .net("x7.Q", "u1.D", "u2.B")
                .net("u1.Y", "x1.C", "x2.C", "x3.C", "u5.A").net("u4.Y", "u5.B")
                .net("u5.Y", clear.toArray(String[]::new)).net("por1.Y", "x1.R", "x2.R", "x3.R")
                .net("x1.Q", "d1.A", "u2.A").net("u2.Y", "x2.D").net("x2.Q", "d2.A", "u3.A").net("u3.Y", "x3.D")
                .net("x3.Q", "d3.A").net("x3.nQ", "d4.A");
    }

    /// A controller that counts all the time, for the glitch at the transition from state 3 to 4: a ripple counter
    /// of T flip-flops or the synchronous counter, the decoder, and the lights directly or behind the register.
    static Def glitch(final String id, final String name, final boolean synchronous, final boolean register) {
        final var def = new Def(id, name)
                .part("por1", "power-on-reset", 0, 0).part("y1", "clock", 0, 4)
                .part("k1", "constant", 0, 10, "value", "1");
        final var nets = new LinkedHashMap<String, List<String>>();
        final java.util.function.BiConsumer<String, String> net = (from, to) ->
                nets.computeIfAbsent(from, _ -> new ArrayList<>()).add(to);
        final var d = synchronous ? 2 : 4;
        final String[] q;
        if (synchronous) {
            def.part("x1", "lib:counter-3bit-sync", 1, 0);
            net.accept("y1.Y", "x1.C");
            net.accept("k1.Y", "x1.E");
            net.accept("por1.Y", "x1.R");
            q = new String[] {"x1.Q0", "x1.Q1", "x1.Q2"};
        } else {
            for (var k = 1; k <= 3; k++) {
                def.part("f" + k, "lib:t-flipflop", k, 8 * (k - 1));
                net.accept("k1.Y", (k == 1 ? "" : "~") + "f" + k + ".T");
                net.accept("por1.Y", (k == 1 ? "" : "~") + "f" + k + ".R");
            }
            net.accept("y1.Y", "f1.C");
            net.accept("f1.Q", "f2.C");
            net.accept("f2.Q", "f3.C");
            q = new String[] {"f1.Q", "f2.Q", "f3.Q"};
        }
        def.part("x3", "lib:traffic-light-decoder", d, 0)
                .part("tp1", "probe", d, 50, "name", "C");
        net.accept("y1.Y", "~tp1.A");
        for (var k = 0; k < 3; k++) {
            def.part("tp" + (k + 2), "probe", d, 53 + 3 * k, "name", "Q" + k, "group", "state", "bit",
                    String.valueOf(k));
            net.accept(q[k], "x3.Q" + k);
            net.accept(q[k], "tp" + (k + 2) + ".A");
        }
        def.part("tp5", "probe", d + 1, 50, "name", "G1");
        net.accept("x3.G1", "tp5.A");
        final String[] lamps = {"tl1.R", "tl1.Y", "tl1.G", "tl2.R", "tl2.G"};
        final String[] decoded = {"x3.R1", "x3.Y1", "x3.G1", "x3.R2", "x3.G2"};
        final var lights = register ? d + 2 : d + 1;
        def.part("tl1", "traffic-light", lights, 0).part("tl2", "traffic-light", lights, 10, "lamps", "2");
        if (register) {
            def.part("x4", "lib:register-5", d + 1, 0)
                    .part("tp6", "probe", lights, 20, "name", "lampG1");
            net.accept("y1.Y", "~x4.C");
            net.accept("por1.Y", "~x4.R");
            for (var k = 0; k < 5; k++) {
                net.accept(decoded[k], "x4.D" + k);
                net.accept("x4.Q" + k, lamps[k]);
            }
            net.accept("x4.Q2", "tp6.A");
        } else {
            for (var k = 0; k < 5; k++) {
                net.accept(decoded[k], lamps[k]);
            }
        }
        nets.forEach((from, to) -> def.net(from, to.toArray(String[]::new)));
        return def;
    }

    /// The digits 0 to 9 in 5×7 dots, one row per word from the top, the left dot in bit 4.
    static final int[][] DIGITS = {
        {14, 17, 19, 21, 25, 17, 14}, {4, 12, 4, 4, 4, 4, 14}, {14, 17, 1, 2, 4, 8, 31}, {31, 2, 4, 2, 1, 17, 14},
        {2, 6, 10, 18, 31, 2, 2}, {31, 16, 30, 1, 1, 17, 14}, {6, 8, 16, 30, 17, 17, 14}, {31, 1, 2, 4, 8, 8, 8},
        {14, 17, 17, 14, 17, 17, 14}, {14, 17, 17, 15, 1, 2, 12}};

    /// A digit on a 5×7 dot matrix: a slow decade counter selects the character (A3 to A6 of the ROM), a fast
    /// counter the row (A0 to A2); the ROM drives the columns, the decoder the rows. Every character takes a block
    /// of 8 words, the eighth stays empty.
    static Def romMatrix() {
        var content = RomContent.EMPTY;
        for (var digit = 0; digit < DIGITS.length; digit++) {
            for (var row = 0; row < DIGITS[digit].length; row++) {
                content = content.with(8 * digit + row, DIGITS[digit][row]);
            }
        }
        final var def = new Def("rom-matrix", "Digit on a dot matrix")
                .part("y2", "clock", 0, 0, "frequency", "1000").part("y1", "clock", 0, 16)
                .part("k1", "constant", 0, 24)
                .part("x2", "lib:counter-4bit", 1, 0).part("x1", "lib:decade-counter", 1, 16)
                .part("x3", "lib:decoder-3to8", 2, 0)
                .part("rom1", "rom", 2, 18, "address-bits", "7", "data-bits", "5", "delay", "10", "content",
                        content.format())
                .part("ds1", "dot-matrix", 3, 4)
                .net("y2.Y", "x2.C").net("y1.Y", "x1.C").net("k1.Y", "x2.R", "x1.R");
        for (var i = 0; i < 3; i++) {
            def.net("x2.Q" + i, "x3.A" + i, "rom1.A" + i);
        }
        for (var i = 0; i < 4; i++) {
            def.net("x1.Q" + i, "rom1.A" + (i + 3));
        }
        for (var row = 0; row < 7; row++) {
            def.part("tp" + (row + 1), "probe", 3, 20 + 3 * row, "name", "R" + row)
                    .net("x3.Y" + row, "ds1.R" + row, "tp" + (row + 1) + ".A");
        }
        for (var column = 0; column < 5; column++) {
            def.net("rom1.D" + column, "ds1.C" + column);
        }
        return def;
    }

    /// Writes the files.
    ///
    /// @param args not used
    /// @throws Exception if a file cannot be written or a layout does not work out
    public static void main(final String[] args) throws Exception {
        final var libDir = LIBRARY_DIRECTORY;
        final var exampleDir = EXAMPLE_DIRECTORY;
        for (final var def : library()) {
            final var circuit = layout(def);
            LIBRARY.put("lib:" + def.id, circuit);
            write(libDir.resolve(def.id + ".nandscape"), new Project(def.id, List.of(circuit)));
            System.out.println("library " + def.id + ": " + circuit.components().size() + " components, "
                    + circuit.wires().size() + " wires");
        }
        for (final var def : examples()) {
            final var circuit = layout(def);
            final var main = new Circuit("main", circuit.name(), circuit.components(), circuit.junctions(),
                    circuit.wires());
            write(exampleDir.resolve(def.id + ".nandscape"), new Project("main", List.of(main)));
            System.out.println("example " + def.id);
        }
    }

    static void write(final Path file, final Project project) throws Exception {
        Files.createDirectories(file.getParent());
        try (var out = new FileOutputStream(file.toFile())) {
            new ProjectWriter().write(project, out);
        }
    }
}
