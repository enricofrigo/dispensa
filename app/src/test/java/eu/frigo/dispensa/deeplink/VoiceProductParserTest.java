package eu.frigo.dispensa.deeplink;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class VoiceProductParserTest {

    private static final LocalDate REF_DATE = LocalDate.of(2026, 12, 19);

    private List<StorageLocation> sampleLocations() {
        StorageLocation pantry = new StorageLocation("Dispensa", PredefinedData.LOCATION_PANTRY, 0, true, true);
        StorageLocation fridge = new StorageLocation("Frigo", PredefinedData.LOCATION_FRIDGE, 1, true, false);
        StorageLocation freezer = new StorageLocation("Freezer", PredefinedData.LOCATION_FREEZER, 2, true, false);
        StorageLocation cellar = new StorageLocation("Cantina", "custom_cantina", 3, false, false);
        return Arrays.asList(pantry, fridge, freezer, cellar);
    }

    @Test
    public void parsesItalianRelativeDaysAndFridge() {
        VoiceProductParser.ParsedVoiceProduct result = VoiceProductParser.parse(
                null, "Latte scade tra 3 giorni in frigo", REF_DATE, sampleLocations());

        assertEquals("Latte", result.productName);
        assertEquals(1, result.quantity);
        assertEquals(LocalDate.of(2026, 12, 22), result.expiryDate);
        assertEquals(PredefinedData.LOCATION_FRIDGE, result.locationInternalKey);
    }

    @Test
    public void parsesItalianLeadingCommandQuantityAndMonthName() {
        VoiceProductParser.ParsedVoiceProduct result = VoiceProductParser.parse(
                null, "Aggiungi 2 yogurt scadenza 22 dicembre frigo", REF_DATE, sampleLocations());

        assertEquals("Yogurt", result.productName);
        assertEquals(2, result.quantity);
        assertEquals(LocalDate.of(2026, 12, 22), result.expiryDate);
        assertEquals(PredefinedData.LOCATION_FRIDGE, result.locationInternalKey);
    }

    @Test
    public void parsesYearRolloverWhenDateAlreadyPassed() {
        VoiceProductParser.ParsedVoiceProduct result = VoiceProductParser.parse(
                null, "Pasta scade il 5 gennaio in dispensa", REF_DATE, sampleLocations());

        assertEquals("Pasta", result.productName);
        assertEquals(1, result.quantity);
        assertEquals(LocalDate.of(2027, 1, 5), result.expiryDate);
        assertEquals(PredefinedData.LOCATION_PANTRY, result.locationInternalKey);
    }

    @Test
    public void parsesTomorrowAndFreezerAlias() {
        VoiceProductParser.ParsedVoiceProduct result = VoiceProductParser.parse(
                null, "Due mozzarelle domani nel congelatore", REF_DATE, sampleLocations());

        assertEquals("Mozzarelle", result.productName);
        assertEquals(2, result.quantity);
        assertEquals(LocalDate.of(2026, 12, 20), result.expiryDate);
        assertEquals(PredefinedData.LOCATION_FREEZER, result.locationInternalKey);
    }

    @Test
    public void parsesCustomLocationName() {
        VoiceProductParser.ParsedVoiceProduct result = VoiceProductParser.parse(
                null, "Vino rosso in cantina", REF_DATE, sampleLocations());

        assertEquals("Vino rosso", result.productName);
        assertEquals(1, result.quantity);
        assertNull(result.expiryDate);
        assertEquals("custom_cantina", result.locationInternalKey);
    }

    @Test
    public void parsesNumericDateAndWeeks() {
        VoiceProductParser.ParsedVoiceProduct numeric = VoiceProductParser.parse(
                null, "3 uova 25/12/2026 frigo", REF_DATE, sampleLocations());
        assertEquals("Uova", numeric.productName);
        assertEquals(3, numeric.quantity);
        assertEquals(LocalDate.of(2026, 12, 25), numeric.expiryDate);
        assertEquals(PredefinedData.LOCATION_FRIDGE, numeric.locationInternalKey);

        VoiceProductParser.ParsedVoiceProduct weeks = VoiceProductParser.parse(
                null, "Marmellata fra 2 settimane", REF_DATE, sampleLocations());
        assertEquals("Marmellata", weeks.productName);
        assertEquals(LocalDate.of(2027, 1, 2), weeks.expiryDate);
        assertNull(weeks.locationInternalKey);
    }

    @Test
    public void parsesEnglishVoicePhrase() {
        VoiceProductParser.ParsedVoiceProduct result = VoiceProductParser.parse(
                null, "Add 2 milk expires in 3 days in fridge", REF_DATE, sampleLocations());

        assertEquals("Milk", result.productName);
        assertEquals(2, result.quantity);
        assertEquals(LocalDate.of(2026, 12, 22), result.expiryDate);
        assertEquals(PredefinedData.LOCATION_FRIDGE, result.locationInternalKey);
    }

    @Test
    public void handlesNameOnlyGracefully() {
        VoiceProductParser.ParsedVoiceProduct result = VoiceProductParser.parse(
                null, "Pane fresco", REF_DATE, sampleLocations());

        assertEquals("Pane fresco", result.productName);
        assertEquals(1, result.quantity);
        assertNull(result.expiryDate);
        assertNull(result.locationInternalKey);
    }

    @Test
    public void parsesDottedSpacedOrdinalAndMonthYearDates() {
        VoiceProductParser.ParsedVoiceProduct dotted = VoiceProductParser.parse(
                null, "Latte data di scadenza 25.12.2026 frigo", REF_DATE, sampleLocations());
        assertEquals("Latte", dotted.productName);
        assertEquals(LocalDate.of(2026, 12, 25), dotted.expiryDate);
        assertEquals(PredefinedData.LOCATION_FRIDGE, dotted.locationInternalKey);

        VoiceProductParser.ParsedVoiceProduct spaced = VoiceProductParser.parse(
                null, "Burro 25 12 2026 frigo", REF_DATE, sampleLocations());
        assertEquals("Burro", spaced.productName);
        assertEquals(LocalDate.of(2026, 12, 25), spaced.expiryDate);

        VoiceProductParser.ParsedVoiceProduct ordinal = VoiceProductParser.parse(
                null, "Prosciutto 1° gennaio frigo", REF_DATE, sampleLocations());
        assertEquals("Prosciutto", ordinal.productName);
        assertEquals(LocalDate.of(2027, 1, 1), ordinal.expiryDate);

        VoiceProductParser.ParsedVoiceProduct primoDi = VoiceProductParser.parse(
                null, "Biscotti il primo di febbraio dispensa", REF_DATE, sampleLocations());
        assertEquals("Biscotti", primoDi.productName);
        assertEquals(LocalDate.of(2027, 2, 1), primoDi.expiryDate);

        VoiceProductParser.ParsedVoiceProduct monthYear = VoiceProductParser.parse(
                null, "Riso scadenza gennaio 2027 dispensa", REF_DATE, sampleLocations());
        assertEquals("Riso", monthYear.productName);
        assertEquals(LocalDate.of(2027, 1, 31), monthYear.expiryDate);

        VoiceProductParser.ParsedVoiceProduct oneYear = VoiceProductParser.parse(
                null, "Olio scade tra un anno dispensa", REF_DATE, sampleLocations());
        assertEquals("Olio", oneYear.productName);
        assertEquals(LocalDate.of(2027, 12, 19), oneYear.expiryDate);

        VoiceProductParser.ParsedVoiceProduct scadenzaAUnAnno = VoiceProductParser.parse(
                null, "Minestrone freezer scadenza a un anno", REF_DATE, sampleLocations());
        assertEquals("Minestrone", scadenzaAUnAnno.productName);
        assertEquals(PredefinedData.LOCATION_FREEZER, scadenzaAUnAnno.locationInternalKey);
        assertEquals(LocalDate.of(2027, 12, 19), scadenzaAUnAnno.expiryDate);

        VoiceProductParser.ParsedVoiceProduct scadenzaTreGiorni = VoiceProductParser.parse(
                null, "Latte scadenza 3 giorni frigo", REF_DATE, sampleLocations());
        assertEquals("Latte", scadenzaTreGiorni.productName);
        assertEquals(PredefinedData.LOCATION_FRIDGE, scadenzaTreGiorni.locationInternalKey);
        assertEquals(LocalDate.of(2026, 12, 22), scadenzaTreGiorni.expiryDate);

        VoiceProductParser.ParsedVoiceProduct scadenzaSeiMesi = VoiceProductParser.parse(
                null, "Pasta scadenza 6 mesi dispensa", REF_DATE, sampleLocations());
        assertEquals("Pasta", scadenzaSeiMesi.productName);
        assertEquals(PredefinedData.LOCATION_PANTRY, scadenzaSeiMesi.locationInternalKey);
        assertEquals(LocalDate.of(2027, 6, 19), scadenzaSeiMesi.expiryDate);
    }

    @Test
    public void mapsAppLocalesToFullBcp47SpeechLanguageTags() {
        assertEquals("it-IT", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("it")));
        assertEquals("en-US", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("en")));
        assertEquals("de-DE", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("de")));
        assertEquals("el-GR", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("el")));
        assertEquals("pt-BR", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("pt-BR")));
        assertEquals("ru-RU", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("ru")));
        assertEquals("cs-CZ", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("cs")));
        assertEquals("ca-ES", eu.frigo.dispensa.util.LocaleHelper.toSpeechLanguageTag(java.util.Locale.forLanguageTag("ca")));
    }
}
