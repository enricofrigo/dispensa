package eu.frigo.dispensa.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SettingsFragmentTelegramUrlTest {

    @Test
    public void buildTelegramBotUrl_playRelease() {
        String url = SettingsFragment.buildTelegramBotUrl("0.1.24", "play", 35);
        assertEquals("https://t.me/dispensaissuesbot?start=v0_1_24_play_api35", url);
    }

    @Test
    public void buildTelegramBotUrl_fdroidSuffixDeduplicated() {
        String url = SettingsFragment.buildTelegramBotUrl("0.1.24-fdroid", "fdroid", 34);
        assertEquals("https://t.me/dispensaissuesbot?start=v0_1_24_fdroid_api34", url);
    }

    @Test
    public void buildTelegramBotUrl_enforcesTelegramStartConstraints() {
        String url = SettingsFragment.buildTelegramBotUrl(
                "0.1.24-beta.12345678901234567890123456789012345678901234567890",
                "play",
                36
        );
        String prefix = SettingsFragment.URL_TELEGRAM_ISSUES_BOT + "?start=";
        assertTrue(url.startsWith(prefix));
        String param = url.substring(prefix.length());
        assertTrue(param.length() <= 64);
        assertTrue(param.matches("[A-Za-z0-9_-]+"));
    }
}
