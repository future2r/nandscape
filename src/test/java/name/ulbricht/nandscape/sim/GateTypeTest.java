package name.ulbricht.nandscape.sim;

import java.util.List;

import org.junit.jupiter.api.Test;

import static name.ulbricht.nandscape.sim.Logic.ONE;
import static name.ulbricht.nandscape.sim.Logic.UNKNOWN;
import static name.ulbricht.nandscape.sim.Logic.ZERO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GateTypeTest {

    /// The values of `a` and `b` in the order of the expected results below.
    private static final Logic[] VALUES = {ZERO, ONE, UNKNOWN};

    @Test
    void not() {
        assertEquals(ONE, GateType.NOT.evaluate(List.of(ZERO)));
        assertEquals(ZERO, GateType.NOT.evaluate(List.of(ONE)));
        assertEquals(UNKNOWN, GateType.NOT.evaluate(List.of(UNKNOWN)));
    }

    @Test
    void and() {
        assertTable(GateType.AND, "000", "01X", "0XX");
    }

    @Test
    void or() {
        assertTable(GateType.OR, "01X", "111", "X1X");
    }

    @Test
    void nand() {
        assertTable(GateType.NAND, "111", "10X", "1XX");
    }

    @Test
    void nor() {
        assertTable(GateType.NOR, "10X", "000", "X0X");
    }

    @Test
    void xor() {
        assertTable(GateType.XOR, "01X", "10X", "XXX");
    }

    @Test
    void moreInputs() {
        assertEquals(ONE, GateType.AND.evaluate(List.of(ONE, ONE, ONE, ONE)));
        assertEquals(ZERO, GateType.AND.evaluate(List.of(ONE, UNKNOWN, ZERO)));
        assertEquals(UNKNOWN, GateType.OR.evaluate(List.of(ZERO, UNKNOWN, ZERO, ZERO)));
        assertEquals(ONE, GateType.XOR.evaluate(List.of(ONE, ONE, ONE)));
        assertEquals(ZERO, GateType.XOR.evaluate(List.of(ONE, ONE, ONE, ONE)));
        assertEquals(ONE, GateType.NOR.evaluate(List.of(ZERO, ZERO, ZERO)));
    }

    @Test
    void wrongNumberOfInputsIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> GateType.NOT.evaluate(List.of(ONE, ONE)));
        assertThrows(IllegalArgumentException.class, () -> GateType.AND.evaluate(List.of(ONE)));
        assertThrows(IllegalArgumentException.class,
                () -> GateType.NAND.evaluate(List.of(ONE, ONE, ONE, ONE, ONE)));
    }

    /// Checks all nine combinations of two inputs.
    ///
    /// @param rows one row per value of `a` (0, 1, X), one character per value of `b` (0, 1, X)
    private static void assertTable(final GateType type, final String... rows) {
        for (var a = 0; a < VALUES.length; a++) {
            for (var b = 0; b < VALUES.length; b++) {
                final var result = type.evaluate(List.of(VALUES[a], VALUES[b]));
                assertEquals(rows[a].charAt(b), result.symbol(), type + " " + VALUES[a] + " " + VALUES[b]);
            }
        }
    }
}
