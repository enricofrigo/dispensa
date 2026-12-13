package eu.frigo.dispensa.data.product;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class SyntheticBarcodeGeneratorTest {

    @Test
    public void generate_isDeterministicForSameNormalizedName() {
        String a = SyntheticBarcodeGenerator.generate("Caffè  Macinato");
        String b = SyntheticBarcodeGenerator.generate("  caffe macinato ");
        String c = SyntheticBarcodeGenerator.generate("CAFFÈ MACINATO");

        assertEquals(a, b);
        assertEquals(b, c);
        assertTrue(a.startsWith(SyntheticBarcodeGenerator.PREFIX));
        assertEquals(SyntheticBarcodeGenerator.PREFIX.length() + SyntheticBarcodeGenerator.HASH_HEX_LENGTH, a.length());
        assertTrue(a.matches("^LOCAL_[0-9A-F]{12}$"));
    }

    @Test
    public void generate_producesDifferentCodesForDifferentNames() {
        String pane = SyntheticBarcodeGenerator.generate("Pane fresco");
        String latte = SyntheticBarcodeGenerator.generate("Latte intero");
        assertNotEquals(pane, latte);
    }

    @Test(expected = IllegalArgumentException.class)
    public void generate_throwsOnBlankName() {
        SyntheticBarcodeGenerator.generate("   ");
    }

    @Test(expected = IllegalArgumentException.class)
    public void generate_throwsOnNullName() {
        SyntheticBarcodeGenerator.generate(null);
    }

    @Test
    public void isSynthetic_detectsLocalPrefixAndIgnoresRealEan() {
        assertTrue(SyntheticBarcodeGenerator.isSynthetic(SyntheticBarcodeGenerator.generate("Mele bio")));
        assertTrue(SyntheticBarcodeGenerator.isSynthetic("LOCAL_1234567890AB"));
        assertTrue(SyntheticBarcodeGenerator.isSynthetic("  LOCAL_ABCDEF123456  "));
        assertFalse(SyntheticBarcodeGenerator.isSynthetic("8001505005707"));
        assertFalse(SyntheticBarcodeGenerator.isSynthetic(""));
        assertFalse(SyntheticBarcodeGenerator.isSynthetic(null));
    }

    @Test
    public void normalizeName_stripsDiacriticsAndCollapsesSpaces() {
        assertEquals("caffe e latte", SyntheticBarcodeGenerator.normalizeName("  Caffè   e   Lattè "));
        assertEquals("", SyntheticBarcodeGenerator.normalizeName("   "));
        assertEquals("", SyntheticBarcodeGenerator.normalizeName(null));
    }
}
