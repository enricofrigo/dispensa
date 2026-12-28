package eu.frigo.dispensa.data.backup;

import org.junit.Assert;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public class CsvPantryCodecTest {

    private static ByteArrayInputStream utf8(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void parseValidSemicolonCsvWithBomAndBothDateFormats() throws Exception {
        String csv = "\uFEFFpantry;name;expiry;quantity;location;barcode;notes\n"
                + "Casa Torino;Farina di riso;28/06/2026;2;Dispensa;800123;\"Nota; con \"\"apici\"\"\"\n"
                + "Casa Montagna;Origano;2026-12-15;;Frigo;;\n";

        CsvPantryCodec.ParseResult result = CsvPantryCodec.parseAndValidate(utf8(csv));
        Assert.assertTrue(result.isFullyValid());
        Assert.assertEquals(2, result.validRows.size());

        CsvPantryCodec.CsvRow first = result.validRows.get(0);
        Assert.assertEquals("Casa Torino", first.pantry);
        Assert.assertEquals("Farina di riso", first.name);
        Assert.assertNotNull(first.expiryTimestampMs);
        Assert.assertEquals(2, first.quantity);
        Assert.assertEquals("Dispensa", first.location);
        Assert.assertEquals("800123", first.barcode);
        Assert.assertEquals("Nota; con \"apici\"", first.notes);

        CsvPantryCodec.CsvRow second = result.validRows.get(1);
        Assert.assertEquals(1, second.quantity); // default quantity
        Assert.assertNotNull(second.expiryTimestampMs);
    }

    @Test
    public void parseValidCommaCsvWithItalianHeaders() throws Exception {
        String csv = "dispensa,nome,scadenza,quantità,posizione,barcode,note\n"
                + "Casa,Latte,10/01/2027,3,Frigo,800999,Parzialmente scremato\n";

        CsvPantryCodec.ParseResult result = CsvPantryCodec.parseAndValidate(utf8(csv));
        Assert.assertTrue(result.isFullyValid());
        Assert.assertEquals(1, result.validRows.size());
        Assert.assertEquals("Latte", result.validRows.get(0).name);
        Assert.assertEquals(3, result.validRows.get(0).quantity);
    }

    @Test
    public void validationCollectsRowErrorsWithoutCrashing() throws Exception {
        String csv = "pantry;name;expiry;quantity\n"
                + "Casa;Prodotto OK;10/05/2026;1\n"
                + "Casa;;10/05/2026;1\n"
                + "Casa;Data Errata;32/02/2026;1\n"
                + "Casa;Quantita Errata;10/05/2026;0\n";

        CsvPantryCodec.ParseResult result = CsvPantryCodec.parseAndValidate(utf8(csv));
        Assert.assertFalse(result.hasFatalError());
        Assert.assertFalse(result.isFullyValid());
        Assert.assertEquals(1, result.validRows.size());
        Assert.assertEquals(3, result.rowErrors.size());
        Assert.assertEquals(CsvPantryCodec.RowErrorType.MISSING_NAME, result.rowErrors.get(0).type);
        Assert.assertEquals(CsvPantryCodec.RowErrorType.INVALID_EXPIRY, result.rowErrors.get(1).type);
        Assert.assertEquals(CsvPantryCodec.RowErrorType.INVALID_QUANTITY, result.rowErrors.get(2).type);
    }

    @Test
    public void failsFastWhenFileExceedsByteLimit() throws Exception {
        String csv = "name\nLatte\nBiscotti\n";
        CsvPantryCodec.ParseResult result = CsvPantryCodec.parseAndValidate(utf8(csv), 10L, 100);
        Assert.assertEquals(CsvPantryCodec.FatalError.FILE_TOO_LARGE, result.fatalError);
    }

    @Test
    public void failsFastWhenRowCountExceedsLimit() throws Exception {
        String csv = "name\nA\nB\nC\n";
        CsvPantryCodec.ParseResult result = CsvPantryCodec.parseAndValidate(utf8(csv), 1024L, 2);
        Assert.assertEquals(CsvPantryCodec.FatalError.TOO_MANY_ROWS, result.fatalError);
    }

    @Test
    public void failsFastWhenNameHeaderMissing() throws Exception {
        String csv = "pantry;expiry;quantity\nCasa;10/05/2026;1\n";
        CsvPantryCodec.ParseResult result = CsvPantryCodec.parseAndValidate(utf8(csv));
        Assert.assertEquals(CsvPantryCodec.FatalError.MISSING_NAME_COLUMN, result.fatalError);
    }

    @Test
    public void exportAndReimportRoundTripPreservesFields() throws Exception {
        Long ts = CsvPantryCodec.parseDateStrict("28/06/2026");
        List<CsvPantryCodec.CsvRow> rows = Arrays.asList(
                new CsvPantryCodec.CsvRow(2, "Casa Torino", "Olio di lino", ts, 2, "Dispensa", "800111", "Bio; freddo"),
                new CsvPantryCodec.CsvRow(3, "Casa Montagna", "Origano", null, 1, "Spezie", null, null)
        );
        String exported = CsvPantryCodec.exportToCsv(rows, true);
        CsvPantryCodec.ParseResult reimported = CsvPantryCodec.parseAndValidate(utf8(exported));

        Assert.assertTrue(reimported.isFullyValid());
        Assert.assertEquals(2, reimported.validRows.size());
        Assert.assertEquals("Olio di lino", reimported.validRows.get(0).name);
        Assert.assertEquals("Bio; freddo", reimported.validRows.get(0).notes);
        Assert.assertEquals(2, reimported.validRows.get(0).quantity);
        Assert.assertEquals("Origano", reimported.validRows.get(1).name);
        Assert.assertNull(reimported.validRows.get(1).expiryTimestampMs);
    }
}
