package eu.frigo.dispensa.deeplink;

import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class DeepLinkParserTest {

    @Test
    public void parse_shoppingAddWithItemAndQty() {
        DeepLinkAction action = DeepLinkParser.parse(Uri.parse("dispensa://shopping/add?item=Latte%20intero&qty=2"));
        assertTrue(action instanceof DeepLinkAction.ShoppingAdd);
        DeepLinkAction.ShoppingAdd shopping = (DeepLinkAction.ShoppingAdd) action;
        assertEquals("Latte intero", shopping.itemName);
        assertEquals(2, shopping.quantity);
        assertTrue(shopping.hasItem());
    }

    @Test
    public void parse_shoppingAddWithoutItemOpensList() {
        DeepLinkAction action = DeepLinkParser.parse(Uri.parse("dispensa://shopping/add"));
        assertTrue(action instanceof DeepLinkAction.ShoppingAdd);
        assertFalse(((DeepLinkAction.ShoppingAdd) action).hasItem());
    }

    @Test
    public void parse_pantryScanModes() {
        DeepLinkAction inAction = DeepLinkParser.parse(Uri.parse("dispensa://pantry/scan?mode=in"));
        assertTrue(inAction instanceof DeepLinkAction.PantryScan);
        assertEquals(DeepLinkAction.ScanMode.IN, ((DeepLinkAction.PantryScan) inAction).mode);

        DeepLinkAction outAction = DeepLinkParser.parse(Uri.parse("dispensa://pantry/scan?mode=out"));
        assertTrue(outAction instanceof DeepLinkAction.PantryScan);
        assertEquals(DeepLinkAction.ScanMode.OUT, ((DeepLinkAction.PantryScan) outAction).mode);

        DeepLinkAction defaultAction = DeepLinkParser.parse(Uri.parse("dispensa://pantry/scan"));
        assertTrue(defaultAction instanceof DeepLinkAction.PantryScan);
        assertEquals(DeepLinkAction.ScanMode.IN, ((DeepLinkAction.PantryScan) defaultAction).mode);
    }

    @Test
    public void parse_pantryConsume() {
        DeepLinkAction action = DeepLinkParser.parse(Uri.parse("dispensa://pantry/consume?query=Latte"));
        assertTrue(action instanceof DeepLinkAction.PantryConsume);
        assertEquals("Latte", ((DeepLinkAction.PantryConsume) action).query);

        assertNull(DeepLinkParser.parse(Uri.parse("dispensa://pantry/consume?query=%20")));
    }

    @Test
    public void parse_pantryAddManualValidAndInvalidExpiry() {
        DeepLinkAction valid = DeepLinkParser.parse(
                Uri.parse("dispensa://pantry/add-manual?name=Pane%20fresco&expiry=2026-12-15&location=Dispensa&qty=3"));
        assertTrue(valid instanceof DeepLinkAction.PantryAddManual);
        DeepLinkAction.PantryAddManual manual = (DeepLinkAction.PantryAddManual) valid;
        assertEquals("Pane fresco", manual.name);
        assertNotNull(manual.expiryEpochMs);
        assertFalse(manual.expiryInvalid);
        assertEquals("Dispensa", manual.rawLocation);
        assertEquals(3, manual.quantity);

        DeepLinkAction badExpiry = DeepLinkParser.parse(
                Uri.parse("dispensa://pantry/add-manual?name=Mele&expiry=15-12-2026"));
        assertTrue(badExpiry instanceof DeepLinkAction.PantryAddManual);
        assertNull(((DeepLinkAction.PantryAddManual) badExpiry).expiryEpochMs);
        assertTrue(((DeepLinkAction.PantryAddManual) badExpiry).expiryInvalid);
    }

    @Test
    public void parse_pantryVoiceAdd() {
        DeepLinkAction action = DeepLinkParser.parse(Uri.parse("dispensa://pantry/voice-add"));
        assertTrue(action instanceof DeepLinkAction.PantryVoiceAdd);
    }

    @Test
    public void parse_ignoresUnknownSchemesAndPaths() {
        assertNull(DeepLinkParser.parse(Uri.parse("https://enricofrigo.github.io/dispensa")));
        assertNull(DeepLinkParser.parse(Uri.parse("dispensa://unknown/path")));
        assertNull(DeepLinkParser.parse(null));
    }
}
