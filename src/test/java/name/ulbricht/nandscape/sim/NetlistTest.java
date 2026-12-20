package name.ulbricht.nandscape.sim;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetlistTest {

    @Test
    void knowsDriversAndReaders() {
        final var netlist = Netlist.builder()
                .source("a", "a", Logic.ONE)
                .gate("g1", GateType.AND, 1, "y", "a", "a")
                .gate("g2", GateType.NOT, 1, "z", "a")
                .build();

        assertEquals(netlist.primitive("a"), netlist.driver(netlist.net("a")).orElseThrow());
        assertEquals(List.of(netlist.primitive("g1"), netlist.primitive("g2")), netlist.readers(netlist.net("a")));
        assertTrue(netlist.readers(netlist.net("y")).isEmpty());
    }

    @Test
    void aNetWithTwoDriversIsRejected() {
        final var builder = Netlist.builder()
                .source("a", "y", Logic.ONE)
                .gate("g", GateType.NOT, 1, "y", "b");
        assertThrows(IllegalArgumentException.class, builder::build);
    }

    @Test
    void aPathIsUsedOnce() {
        final var builder = Netlist.builder().source("a", "a", Logic.ONE);
        assertThrows(IllegalArgumentException.class, () -> builder.source("a", "b", Logic.ZERO));
    }

    @Test
    void delayAndFrequencyAreChecked() {
        final var builder = Netlist.builder();
        assertThrows(IllegalArgumentException.class, () -> builder.gate("g", GateType.NOT, 0, "y", "a"));
        assertThrows(IllegalArgumentException.class, () -> builder.gate("g", GateType.NOT, 1001, "y", "a"));
        assertThrows(IllegalArgumentException.class, () -> builder.gate("g", GateType.AND, 1, "y", "a"));
        assertThrows(IllegalArgumentException.class, () -> builder.clock("c", "c", 0.05));
        assertThrows(IllegalArgumentException.class, () -> builder.clock("c", "c", 1001));
    }

    @Test
    void halfPeriodOfAClock() {
        assertEquals(500_000, new Primitive.Clock("c", Netlist.builder().net("c"), 1000).halfPeriod());
        assertEquals(5_000_000_000L, new Primitive.Clock("c", Netlist.builder().net("c"), 0.1).halfPeriod());
    }
}
