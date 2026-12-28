package eu.frigo.dispensa.util;

import org.junit.Test;

import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class CategoryTagHelperTest {

    @Test
    public void addsActiveLocalePrefixWhenMissing() {
        assertEquals("en:dairy", CategoryTagHelper.normalizeTag("dairy", Locale.ENGLISH));
        assertEquals("it:latticini", CategoryTagHelper.normalizeTag("latticini", Locale.ITALIAN));
        assertEquals("de:Milchprodukte", CategoryTagHelper.normalizeTag("Milchprodukte", Locale.GERMAN));
        assertEquals("ca:làctics", CategoryTagHelper.normalizeTag("làctics", Locale.forLanguageTag("ca")));
        assertEquals("pt:laticínios", CategoryTagHelper.normalizeTag("laticínios", Locale.forLanguageTag("pt-BR")));
        assertEquals("cs:mléčné", CategoryTagHelper.normalizeTag("mléčné", Locale.forLanguageTag("cs")));
    }

    @Test
    public void preservesExplicitLanguagePrefixAndNormalizesPrefixCase() {
        assertEquals("en:dairy", CategoryTagHelper.normalizeTag("en:dairy", Locale.ITALIAN));
        assertEquals("fr:fromage", CategoryTagHelper.normalizeTag("fr:fromage", Locale.forLanguageTag("ca")));
        assertEquals("de:Obst", CategoryTagHelper.normalizeTag("DE:Obst", Locale.ITALIAN));
        assertEquals("en:gluten-free", CategoryTagHelper.normalizeTag("  EN: gluten-free  ", Locale.GERMAN));
    }

    @Test
    public void trimsInputAndReturnsNullForBlankOrPrefixOnly() {
        assertEquals("ca:pizza", CategoryTagHelper.normalizeTag("  pizza  ", Locale.forLanguageTag("ca")));
        assertNull(CategoryTagHelper.normalizeTag(null, Locale.ENGLISH));
        assertNull(CategoryTagHelper.normalizeTag("", Locale.ENGLISH));
        assertNull(CategoryTagHelper.normalizeTag("   ", Locale.ENGLISH));
        assertNull(CategoryTagHelper.normalizeTag("en:", Locale.ITALIAN));
        assertNull(CategoryTagHelper.normalizeTag("it:   ", Locale.ENGLISH));
    }

    @Test
    public void fallsBackToEnglishWhenLocaleIsMissingOrInvalid() {
        assertEquals("en", CategoryTagHelper.resolveLanguagePrefix(null));
        assertEquals("en", CategoryTagHelper.resolveLanguagePrefix(Locale.ROOT));
        assertEquals("en", CategoryTagHelper.resolveLanguagePrefix(Locale.forLanguageTag("und")));
        assertEquals("en:organic", CategoryTagHelper.normalizeTag("organic", (Locale) null));
        assertEquals("en:organic", CategoryTagHelper.normalizeTag("organic", Locale.ROOT));
    }
}
