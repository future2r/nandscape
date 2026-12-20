package name.ulbricht.nandscape.edit;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.model.PrimitiveType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PropertyTest {

    @Test
    void valuesAreCheckedAndNormalized() {
        assertEquals(Optional.of("3"), Property.INPUTS.normalize(" 3"));
        assertEquals(Optional.empty(), Property.INPUTS.normalize("5"));
        assertEquals(Optional.of("1000"), Property.DELAY.normalize("1000"));
        assertEquals(Optional.empty(), Property.DELAY.normalize("1.5"));
        assertEquals(Optional.of("2.5"), Property.FREQUENCY.normalize("2,50"));
        assertEquals(Optional.of("0.1"), Property.FREQUENCY.normalize(".1"));
        assertEquals(Optional.of("100"), Property.FREQUENCY.normalize("1e2"));
        assertEquals(Optional.empty(), Property.FREQUENCY.normalize("0.05"));
        assertEquals(Optional.empty(), Property.FREQUENCY.normalize("fast"));
        assertEquals(Optional.of("1"), Property.INITIAL.normalize("1"));
        assertEquals(Optional.empty(), Property.VALUE.normalize("2"));
        assertEquals(Optional.of("green"), Property.COLOR.normalize("green"));
        assertEquals(Optional.empty(), Property.COLOR.normalize("blue"));
        assertEquals(Optional.of("Q0"), Property.NAME.normalize(" Q0 "));
        assertEquals(Optional.empty(), Property.NAME.normalize("a.b"));
        assertEquals(Optional.empty(), Property.NAME.normalize("a b"));
        assertEquals(Optional.of("any text"), Property.TEXT.normalize("any text"));
    }

    @Test
    void propertiesBelongToTypes() {
        assertTrue(Property.DELAY.appliesTo(PrimitiveType.NOT));
        assertFalse(Property.INPUTS.appliesTo(PrimitiveType.NOT));
        assertTrue(Property.NAME.appliesTo(PrimitiveType.OUTPUT_PIN));
        assertFalse(Property.COLOR.appliesTo(PrimitiveType.SWITCH));
        assertEquals(Optional.of(Property.FREQUENCY), Property.of("frequency"));
        assertEquals(Optional.empty(), Property.of("size"));
    }

    @Test
    void fieldsRefuseKeysThatCannotLeadToAValidValue() {
        assertTrue(Property.DELAY.accepts(""));
        assertTrue(Property.DELAY.accepts("120"));
        assertFalse(Property.DELAY.accepts("12a"));
        assertFalse(Property.DELAY.accepts("-1"));
        assertFalse(Property.DELAY.accepts("12345"));
        assertTrue(Property.FREQUENCY.accepts("2,5"));
        assertTrue(Property.FREQUENCY.accepts("0."));
        assertFalse(Property.FREQUENCY.accepts("2.5.1"));
        assertFalse(Property.FREQUENCY.accepts("1e3"));
        assertTrue(Property.NAME.accepts("Q0"));
        assertFalse(Property.NAME.accepts("Q 0"));
        assertFalse(Property.NAME.accepts("a.b"));
        assertTrue(Property.TEXT.accepts("Any text. Really."));
    }
}
