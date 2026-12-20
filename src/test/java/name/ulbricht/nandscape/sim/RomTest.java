package name.ulbricht.nandscape.sim;

import java.util.List;

import org.junit.jupiter.api.Test;

import static name.ulbricht.nandscape.sim.Logic.ONE;
import static name.ulbricht.nandscape.sim.Logic.UNKNOWN;
import static name.ulbricht.nandscape.sim.Logic.ZERO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RomTest {

    private static final List<Integer> WORDS = List.of(0b01, 0b10, 0b11);

    private static Primitive.Rom bit(final int bit) {
        final var builder = Netlist.builder();
        return new Primitive.Rom("rom.D" + bit, List.of(builder.net("a0"), builder.net("a1")),
                builder.net("d" + bit), 1, WORDS, bit);
    }

    @Test
    void aWordIsReadAtItsAddressAndMissingWordsAreZero() {
        assertEquals(ONE, bit(0).evaluate(List.of(ZERO, ZERO)));
        assertEquals(ZERO, bit(1).evaluate(List.of(ZERO, ZERO)));
        assertEquals(ZERO, bit(0).evaluate(List.of(ONE, ZERO)));
        assertEquals(ONE, bit(1).evaluate(List.of(ONE, ZERO)));
        assertEquals(ONE, bit(0).evaluate(List.of(ZERO, ONE)));
        assertEquals(ONE, bit(1).evaluate(List.of(ZERO, ONE)));
        // address 3 is beyond the stored words
        assertEquals(ZERO, bit(0).evaluate(List.of(ONE, ONE)));
        assertEquals(ZERO, bit(1).evaluate(List.of(ONE, ONE)));
    }

    @Test
    void anUnknownAddressBitMakesTheOutputUnknown() {
        // even where every word that could be meant has the same bit
        assertEquals(UNKNOWN, bit(1).evaluate(List.of(UNKNOWN, ONE)));
        assertEquals(UNKNOWN, bit(0).evaluate(List.of(ZERO, UNKNOWN)));
    }

    @Test
    void valuesOutOfRangeAreRefused() {
        final var builder = Netlist.builder();
        final var address = List.of(builder.net("a0"));
        final var output = builder.net("d");
        assertThrows(IllegalArgumentException.class, () -> new Primitive.Rom("r", List.of(), output, 1, WORDS, 0));
        assertThrows(IllegalArgumentException.class, () -> new Primitive.Rom("r", address, output, 0, List.of(), 0));
        assertThrows(IllegalArgumentException.class, () -> new Primitive.Rom("r", address, output, 1, List.of(), 8));
        // three words do not fit one address bit
        assertThrows(IllegalArgumentException.class, () -> new Primitive.Rom("r", address, output, 1, WORDS, 0));
    }

    @Test
    void theOutputsFollowTheAddressAfterTheDelay() {
        final var builder = Netlist.builder().source("s0", "a0", ZERO).source("s1", "a1", ZERO);
        final var address = List.of(builder.net("a0"), builder.net("a1"));
        builder.add(new Primitive.Rom("rom.D0", address, builder.net("d0"), 10, WORDS, 0));
        builder.add(new Primitive.Rom("rom.D1", address, builder.net("d1"), 10, WORDS, 1));
        final var simulation = new Simulation(builder.build(), 3);
        simulation.runUntilSettled();
        assertEquals(ONE, simulation.value("d0"));
        assertEquals(ZERO, simulation.value("d1"));

        simulation.runUntil(100);
        simulation.set("s0", ONE);
        simulation.runUntil(109);
        assertEquals(ONE, simulation.value("d0"));
        simulation.runUntil(110);
        assertEquals(ZERO, simulation.value("d0"));
        assertEquals(ONE, simulation.value("d1"));

        // an open address input reads unknown, and so do all outputs
        final var open = Netlist.builder();
        final var openAddress = List.of(open.net("a0"));
        open.add(new Primitive.Rom("rom.D0", openAddress, open.net("d0"), 1, List.of(1, 1), 0));
        final var unknown = new Simulation(open.build(), 3);
        unknown.runUntilSettled();
        assertEquals(UNKNOWN, unknown.value("d0"));
    }
}
