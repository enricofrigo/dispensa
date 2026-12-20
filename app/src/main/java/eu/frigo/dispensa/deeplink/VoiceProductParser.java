package eu.frigo.dispensa.deeplink;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.util.LocationFormatter;

/**
 * Deterministic, offline natural-language parser for hands-free voice product entry.
 * <p>
 * Extracts product name, quantity, expiry date (relative or absolute), and storage location
 * (matching both predefined aliases and custom pantry locations) from spoken text such as:
 * <ul>
 *     <li>{@code "Latte scade tra 3 giorni in frigo"}</li>
 *     <li>{@code "2 yogurt 22 dicembre frigo"}</li>
 *     <li>{@code "Aggiungi pollo scadenza domani in congelatore"}</li>
 *     <li>{@code "Add 3 milk expires in 2 weeks in fridge"}</li>
 * </ul>
 */
public final class VoiceProductParser {

    public static final class ParsedVoiceProduct {
        @NonNull
        public final String rawTranscript;
        @NonNull
        public final String productName;
        public final int quantity;
        @Nullable
        public final LocalDate expiryDate;
        @Nullable
        public final String locationInternalKey;

        public ParsedVoiceProduct(
                @NonNull String rawTranscript,
                @NonNull String productName,
                int quantity,
                @Nullable LocalDate expiryDate,
                @Nullable String locationInternalKey) {
            this.rawTranscript = rawTranscript;
            this.productName = productName;
            this.quantity = Math.max(1, quantity);
            this.expiryDate = expiryDate;
            this.locationInternalKey = locationInternalKey;
        }

        @Nullable
        public Long getExpiryEpochMs() {
            if (expiryDate == null) {
                return null;
            }
            return expiryDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }
    }

    public static final class LocationAlias {
        @NonNull
        public final String normalizedPhrase;
        @NonNull
        public final String internalKey;

        public LocationAlias(@NonNull String normalizedPhrase, @NonNull String internalKey) {
            this.normalizedPhrase = normalizedPhrase;
            this.internalKey = internalKey;
        }
    }

    private static final Pattern LEADING_COMMAND_PATTERN = Pattern.compile(
            "^(?:aggiungi|metti|inserisci|salva|add|put|insert|save)\\b\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final String EXPIRY_PREFIX =
            "(?:(?:(?:con\\s+)?(?:data\\s+(?:di\\s+)?)?(?:scade|scadenza|scad\\.?)|(?:che\\s+)?scade|entro|expires?|expiring|expiry(?:\\s+date)?|best\\s+before)\\s*(?:il|al|a|di|in|on|by)?\\s*)?";

    private static final Pattern ISO_DATE_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX + "(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?=\\s|$)"
    );

    private static final Pattern NUMERIC_DMY_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX + "(?:(?:il|al|on)\\s+)?(\\d{1,2})[/.\\-](\\d{1,2})(?:[/.\\-](\\d{2,4}))?(?=\\s|$)"
    );

    private static final Pattern SPACED_DMY_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX + "(?:(?:il|al|on)\\s+)?(\\d{1,2})\\s+(\\d{1,2})\\s+(\\d{4})(?=\\s|$)"
    );

    private static final Pattern MONTH_YEAR_NUMERIC_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX + "(?:(?:il|al|a|in|on)\\s+)?(\\d{1,2})[/.\\-](\\d{4})(?=\\s|$)"
    );

    private static final String EXPIRY_KEYWORD_REQUIRED =
            "(?:(?:con\\s+)?(?:data\\s+(?:di\\s+)?)?(?:scade|scadenza|scad\\.?)|(?:che\\s+)?scade|entro|expires?|expiring|expiry(?:\\s+date)?|best\\s+before)";

    private static final String NUMBER_WORD_GROUP =
            "\\d+|un|uno|una|due|tre|quattro|cinque|sei|sette|otto|nove|dieci|undici|dodici|quindici|venti|trenta|a|an|one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty|thirty";

    private static final String TIME_UNIT_GROUP =
            "giorn[oi]|settiman[ae]|mes[ei]|ann[oi]|days?|weeks?|months?|years?";

    private static final Pattern RELATIVE_OFFSET_WITH_PREFIX_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_KEYWORD_REQUIRED
                    + "\\s+(?:(?:tra|fra|in|dopo|a|al|di|da|per|for)\\s+)?(" + NUMBER_WORD_GROUP + ")"
                    + "\\s+(" + TIME_UNIT_GROUP + ")(?=\\s|$)"
    );

    private static final Pattern RELATIVE_OFFSET_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)(?:tra|fra|in|dopo|a)\\s+(" + NUMBER_WORD_GROUP + ")"
                    + "\\s+(" + TIME_UNIT_GROUP + ")(?=\\s|$)"
    );

    private static final Pattern RELATIVE_DAY_WORD_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX
                    + "(dopodomani|domani|oggi|day\\s+after\\s+tomorrow|tomorrow|today)(?=\\s|$)"
    );

    private static final Pattern DAY_MONTH_NAME_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX
                    + "(?:(?:il|al|l|on)\\s+)?(\\d{1,2}|primo|first)(?:[°º]|st|nd|rd|th)?\\s+(?:(?:di|of)\\s+)?(\\p{L}+)(?:\\s+(\\d{2,4}))?(?=\\s|$)"
    );

    private static final Pattern MONTH_NAME_DAY_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX
                    + "(?:(?:il|al|on)\\s+)?(\\p{L}+)\\s+(\\d{1,2}|primo|first)(?:[°º]|st|nd|rd|th)?(?:\\s+(\\d{2,4}))?(?=\\s|$)"
    );

    private static final Pattern MONTH_NAME_YEAR_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)" + EXPIRY_PREFIX
                    + "(?:(?:a|di|in|on)\\s+)?(\\p{L}+)\\s+(\\d{4})(?=\\s|$)"
    );

    private static final Pattern LEADING_QTY_PATTERN = Pattern.compile(
            "(?iu)^(\\d+|un|uno|una|due|tre|quattro|cinque|sei|sette|otto|nove|dieci|one|two|three|four|five|six|seven|eight|nine|ten)\\s+(.+)$"
    );

    private static final Pattern EXPLICIT_QTY_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)(?:quantita|qty|x)\\s*(\\d+)(?=\\s|$)|(?:^|\\s)(\\d+)x(?=\\s|$)"
    );

    private static final Pattern LEADING_NOISE_WORDS = Pattern.compile(
            "(?iu)^(?:di|da|in|nel|nella|nello|con|che|per|a|e|the|of|for|with|and|to)\\s+"
    );

    private static final Pattern TRAILING_NOISE_WORDS = Pattern.compile(
            "(?iu)\\s+(?:di|da|in|nel|nella|nello|nell|con|che|per|a|e|il|la|lo|scade|scadenza|entro|the|of|for|with|and|to|expires?)$"
    );

    private static final Map<String, Integer> NUMBER_WORDS = new HashMap<>();
    private static final Map<String, Integer> MONTH_NAMES = new HashMap<>();
    private static final Map<String, String> BUILTIN_LOCATION_ALIASES = new LinkedHashMap<>();

    static {
        NUMBER_WORDS.put("un", 1);
        NUMBER_WORDS.put("uno", 1);
        NUMBER_WORDS.put("una", 1);
        NUMBER_WORDS.put("a", 1);
        NUMBER_WORDS.put("an", 1);
        NUMBER_WORDS.put("one", 1);
        NUMBER_WORDS.put("due", 2);
        NUMBER_WORDS.put("two", 2);
        NUMBER_WORDS.put("tre", 3);
        NUMBER_WORDS.put("three", 3);
        NUMBER_WORDS.put("quattro", 4);
        NUMBER_WORDS.put("four", 4);
        NUMBER_WORDS.put("cinque", 5);
        NUMBER_WORDS.put("five", 5);
        NUMBER_WORDS.put("sei", 6);
        NUMBER_WORDS.put("six", 6);
        NUMBER_WORDS.put("sette", 7);
        NUMBER_WORDS.put("seven", 7);
        NUMBER_WORDS.put("otto", 8);
        NUMBER_WORDS.put("eight", 8);
        NUMBER_WORDS.put("nove", 9);
        NUMBER_WORDS.put("nine", 9);
        NUMBER_WORDS.put("dieci", 10);
        NUMBER_WORDS.put("ten", 10);
        NUMBER_WORDS.put("undici", 11);
        NUMBER_WORDS.put("dodici", 12);
        NUMBER_WORDS.put("quindici", 15);
        NUMBER_WORDS.put("fifteen", 15);
        NUMBER_WORDS.put("venti", 20);
        NUMBER_WORDS.put("twenty", 20);
        NUMBER_WORDS.put("trenta", 30);
        NUMBER_WORDS.put("thirty", 30);
        NUMBER_WORDS.put("primo", 1);
        NUMBER_WORDS.put("first", 1);

        // Italian + English + German/Portuguese common months (normalized, no diacritics)
        putMonth(1, "gennaio", "gen", "january", "jan", "januar", "janeiro");
        putMonth(2, "febbraio", "feb", "february", "februar", "fevereiro");
        putMonth(3, "marzo", "mar", "march", "marz", "marco");
        putMonth(4, "aprile", "apr", "april", "abril");
        putMonth(5, "maggio", "mag", "may", "mai", "maio");
        putMonth(6, "giugno", "giu", "june", "jun", "juni", "junho");
        putMonth(7, "luglio", "lug", "july", "jul", "juli", "julho");
        putMonth(8, "agosto", "ago", "august", "aug");
        putMonth(9, "settembre", "set", "september", "sep", "sept", "setembro");
        putMonth(10, "ottobre", "ott", "october", "oct", "oktober", "okt", "outubro");
        putMonth(11, "novembre", "nov", "november", "novembro");
        putMonth(12, "dicembre", "dic", "december", "dec", "dezember", "dez", "dezembro");

        BUILTIN_LOCATION_ALIASES.put("frigorifero", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_LOCATION_ALIASES.put("frigo", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_LOCATION_ALIASES.put("refrigerator", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_LOCATION_ALIASES.put("fridge", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_LOCATION_ALIASES.put("kuhlschrank", PredefinedData.LOCATION_FRIDGE);
        BUILTIN_LOCATION_ALIASES.put("geladeira", PredefinedData.LOCATION_FRIDGE);

        BUILTIN_LOCATION_ALIASES.put("congelatore", PredefinedData.LOCATION_FREEZER);
        BUILTIN_LOCATION_ALIASES.put("freezer", PredefinedData.LOCATION_FREEZER);
        BUILTIN_LOCATION_ALIASES.put("congelador", PredefinedData.LOCATION_FREEZER);
        BUILTIN_LOCATION_ALIASES.put("gefrierschrank", PredefinedData.LOCATION_FREEZER);
        BUILTIN_LOCATION_ALIASES.put("tiefkuhler", PredefinedData.LOCATION_FREEZER);

        BUILTIN_LOCATION_ALIASES.put("dispensa", PredefinedData.LOCATION_PANTRY);
        BUILTIN_LOCATION_ALIASES.put("pantry", PredefinedData.LOCATION_PANTRY);
        BUILTIN_LOCATION_ALIASES.put("despensa", PredefinedData.LOCATION_PANTRY);
        BUILTIN_LOCATION_ALIASES.put("vorratskammer", PredefinedData.LOCATION_PANTRY);
        BUILTIN_LOCATION_ALIASES.put("speisekammer", PredefinedData.LOCATION_PANTRY);
    }

    private static void putMonth(int month, String... names) {
        for (String name : names) {
            MONTH_NAMES.put(name, month);
        }
    }

    private VoiceProductParser() {
    }

    @NonNull
    public static ParsedVoiceProduct parse(
            @Nullable Context context,
            @Nullable String rawTranscript,
            @NonNull LocalDate referenceDate,
            @Nullable List<StorageLocation> availableLocations) {
        List<LocationAlias> aliases = buildLocationAliases(context, availableLocations);
        return parseWithAliases(rawTranscript, referenceDate, aliases);
    }

    @NonNull
    public static List<LocationAlias> buildLocationAliases(
            @Nullable Context context,
            @Nullable List<StorageLocation> availableLocations) {
        List<LocationAlias> aliases = new ArrayList<>();
        if (availableLocations == null || availableLocations.isEmpty()) {
            for (Map.Entry<String, String> entry : BUILTIN_LOCATION_ALIASES.entrySet()) {
                aliases.add(new LocationAlias(entry.getKey(), entry.getValue()));
            }
            sortAliasesLongestFirst(aliases);
            return aliases;
        }

        Map<String, String> availablePredefinedKeys = new HashMap<>();
        for (StorageLocation loc : availableLocations) {
            if (loc == null || loc.getInternalKey() == null) {
                continue;
            }
            String key = loc.getInternalKey();
            availablePredefinedKeys.put(key.toUpperCase(Locale.ROOT), key);

            addAliasIfValid(aliases, loc.getName(), key);
            addAliasIfValid(aliases, key, key);
            if (context != null && loc.isPredefined()) {
                addAliasIfValid(aliases, LocationFormatter.getLocalizedName(context, loc), key);
            }
        }

        for (Map.Entry<String, String> entry : BUILTIN_LOCATION_ALIASES.entrySet()) {
            String matchingKey = availablePredefinedKeys.get(entry.getValue().toUpperCase(Locale.ROOT));
            if (matchingKey != null) {
                aliases.add(new LocationAlias(entry.getKey(), matchingKey));
            }
        }

        sortAliasesLongestFirst(aliases);
        return aliases;
    }

    private static void addAliasIfValid(List<LocationAlias> aliases, @Nullable String rawPhrase, @NonNull String key) {
        String normalized = SyntheticBarcodeGenerator.normalizeName(rawPhrase);
        if (!normalized.isEmpty()) {
            aliases.add(new LocationAlias(normalized, key));
        }
    }

    private static void sortAliasesLongestFirst(List<LocationAlias> aliases) {
        aliases.sort(Comparator.comparingInt((LocationAlias a) -> a.normalizedPhrase.length()).reversed());
    }

    @NonNull
    public static ParsedVoiceProduct parseWithAliases(
            @Nullable String rawTranscript,
            @NonNull LocalDate referenceDate,
            @Nullable List<LocationAlias> locationAliases) {
        String safeRaw = rawTranscript != null ? rawTranscript.trim() : "";
        if (safeRaw.isEmpty()) {
            return new ParsedVoiceProduct("", "", 1, null, null);
        }

        // Normalize accents/diacritics and punctuation (keeping / and - for dates)
        String normalized = normalizeForParsing(safeRaw);
        normalized = LEADING_COMMAND_PATTERN.matcher(normalized).replaceFirst("").trim();

        // 1. Extract expiry date
        DateExtraction dateResult = extractDate(normalized, referenceDate);
        LocalDate expiryDate = dateResult.date;
        String working = dateResult.remaining;

        // 2. Extract location
        LocationExtraction locationResult = extractLocation(working, locationAliases);
        String locationKey = locationResult.internalKey;
        working = locationResult.remaining;

        // 3. Extract quantity
        QuantityExtraction qtyResult = extractQuantity(working);
        int quantity = qtyResult.quantity;
        working = qtyResult.remaining;

        // 4. Clean residual prepositions/keywords to obtain the product name
        String productName = cleanProductName(working);

        return new ParsedVoiceProduct(safeRaw, productName, quantity, expiryDate, locationKey);
    }

    private static String normalizeForParsing(String raw) {
        String base = SyntheticBarcodeGenerator.normalizeName(raw);
        // Keep '.' when between digits (e.g. 22.12.2026), replace other punctuation with spaces
        String preserveDotsInDates = base.replaceAll("(?<!\\d)\\.|\\.(?!\\d)", " ");
        String cleaned = preserveDotsInDates.replaceAll("[,;:!?\"'()\\[\\]]+", " ");
        return cleaned.replaceAll("\\s+", " ").trim();
    }

    private static final class DateExtraction {
        @Nullable
        final LocalDate date;
        @NonNull
        final String remaining;

        DateExtraction(@Nullable LocalDate date, @NonNull String remaining) {
            this.date = date;
            this.remaining = remaining;
        }
    }

    private static DateExtraction extractDate(String text, LocalDate refDate) {
        // 1. ISO YYYY-MM-DD
        Matcher mIso = ISO_DATE_PATTERN.matcher(text);
        if (mIso.find()) {
            LocalDate parsed = safeDate(parseInt(mIso.group(1)), parseInt(mIso.group(2)), parseInt(mIso.group(3)));
            if (parsed != null) {
                return new DateExtraction(parsed, removeSpan(text, mIso.start(), mIso.end()));
            }
        }

        // 2. Numeric DD/MM[/YYYY] or DD.MM[.YYYY] or DD-MM[-YYYY]
        Matcher mNum = NUMERIC_DMY_PATTERN.matcher(text);
        if (mNum.find()) {
            int day = parseInt(mNum.group(1));
            int month = parseInt(mNum.group(2));
            String yearStr = mNum.group(3);
            LocalDate parsed;
            if (yearStr != null) {
                int year = normalizeYear(parseInt(yearStr));
                parsed = safeDate(year, month, day);
            } else {
                parsed = resolveDayMonthWithRollover(day, month, refDate);
            }
            if (parsed != null) {
                return new DateExtraction(parsed, removeSpan(text, mNum.start(), mNum.end()));
            }
        }

        // 2b. Spaced numeric DD MM YYYY (common in speech recognition)
        Matcher mSpaced = SPACED_DMY_PATTERN.matcher(text);
        if (mSpaced.find()) {
            int day = parseInt(mSpaced.group(1));
            int month = parseInt(mSpaced.group(2));
            int year = parseInt(mSpaced.group(3));
            LocalDate parsed = safeDate(year, month, day);
            if (parsed != null) {
                return new DateExtraction(parsed, removeSpan(text, mSpaced.start(), mSpaced.end()));
            }
        }

        // 2c. Month/Year numeric MM/YYYY (defaults to last day of month)
        Matcher mMonthYearNum = MONTH_YEAR_NUMERIC_PATTERN.matcher(text);
        if (mMonthYearNum.find()) {
            int month = parseInt(mMonthYearNum.group(1));
            int year = parseInt(mMonthYearNum.group(2));
            LocalDate first = safeDate(year, month, 1);
            if (first != null) {
                LocalDate endOfMonth = first.withDayOfMonth(first.lengthOfMonth());
                return new DateExtraction(endOfMonth, removeSpan(text, mMonthYearNum.start(), mMonthYearNum.end()));
            }
        }

        // 3. Relative offset ("scadenza a un anno", "scadenza 3 giorni", "tra 3 giorni", "fra 2 settimane")
        DateExtraction relWithPrefix = matchRelativeOffset(RELATIVE_OFFSET_WITH_PREFIX_PATTERN, text, refDate);
        if (relWithPrefix != null) {
            return relWithPrefix;
        }
        DateExtraction relNoPrefix = matchRelativeOffset(RELATIVE_OFFSET_PATTERN, text, refDate);
        if (relNoPrefix != null) {
            return relNoPrefix;
        }

        // 4. Relative day word ("oggi", "domani", "dopodomani", "today", "tomorrow")
        Matcher mWord = RELATIVE_DAY_WORD_PATTERN.matcher(text);
        if (mWord.find()) {
            String token = mWord.group(1) != null ? mWord.group(1).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ") : "";
            LocalDate parsed = null;
            if ("oggi".equals(token) || "today".equals(token)) {
                parsed = refDate;
            } else if ("domani".equals(token) || "tomorrow".equals(token)) {
                parsed = refDate.plusDays(1);
            } else if ("dopodomani".equals(token) || "day after tomorrow".equals(token)) {
                parsed = refDate.plusDays(2);
            }
            if (parsed != null) {
                return new DateExtraction(parsed, removeSpan(text, mWord.start(), mWord.end()));
            }
        }

        // 5. "22 dicembre [2026]", "1° gennaio", "primo di dicembre"
        Matcher mDayMonth = DAY_MONTH_NAME_PATTERN.matcher(text);
        while (mDayMonth.find()) {
            Integer month = MONTH_NAMES.get(mDayMonth.group(2));
            if (month != null) {
                int day = parseNumberToken(mDayMonth.group(1));
                String yearStr = mDayMonth.group(3);
                LocalDate parsed = yearStr != null
                        ? safeDate(normalizeYear(parseInt(yearStr)), month, day)
                        : resolveDayMonthWithRollover(day, month, refDate);
                if (parsed != null) {
                    return new DateExtraction(parsed, removeSpan(text, mDayMonth.start(), mDayMonth.end()));
                }
            }
        }

        // 6. "december 22 [2026]"
        Matcher mMonthDay = MONTH_NAME_DAY_PATTERN.matcher(text);
        while (mMonthDay.find()) {
            Integer month = MONTH_NAMES.get(mMonthDay.group(1));
            if (month != null) {
                int day = parseNumberToken(mMonthDay.group(2));
                String yearStr = mMonthDay.group(3);
                LocalDate parsed = yearStr != null
                        ? safeDate(normalizeYear(parseInt(yearStr)), month, day)
                        : resolveDayMonthWithRollover(day, month, refDate);
                if (parsed != null) {
                    return new DateExtraction(parsed, removeSpan(text, mMonthDay.start(), mMonthDay.end()));
                }
            }
        }

        // 7. "dicembre 2026" (month + year -> end of month)
        Matcher mMonthYearName = MONTH_NAME_YEAR_PATTERN.matcher(text);
        while (mMonthYearName.find()) {
            Integer month = MONTH_NAMES.get(mMonthYearName.group(1));
            if (month != null) {
                int year = parseInt(mMonthYearName.group(2));
                LocalDate first = safeDate(year, month, 1);
                if (first != null) {
                    LocalDate endOfMonth = first.withDayOfMonth(first.lengthOfMonth());
                    return new DateExtraction(endOfMonth, removeSpan(text, mMonthYearName.start(), mMonthYearName.end()));
                }
            }
        }

        return new DateExtraction(null, text);
    }

    @Nullable
    private static LocalDate resolveDayMonthWithRollover(int day, int month, LocalDate refDate) {
        LocalDate candidate = safeDate(refDate.getYear(), month, day);
        if (candidate == null) {
            return null;
        }
        if (candidate.isBefore(refDate)) {
            LocalDate nextYear = safeDate(refDate.getYear() + 1, month, day);
            if (nextYear != null) {
                return nextYear;
            }
        }
        return candidate;
    }

    @Nullable
    private static DateExtraction matchRelativeOffset(Pattern pattern, String text, LocalDate refDate) {
        Matcher mRel = pattern.matcher(text);
        if (mRel.find()) {
            int amount = parseNumberToken(mRel.group(1));
            String unit = mRel.group(2) != null ? mRel.group(2).toLowerCase(Locale.ROOT) : "";
            if (amount > 0) {
                LocalDate parsed = null;
                if (unit.startsWith("giorn") || unit.startsWith("day")) {
                    parsed = refDate.plusDays(amount);
                } else if (unit.startsWith("settiman") || unit.startsWith("week")) {
                    parsed = refDate.plusWeeks(amount);
                } else if (unit.startsWith("mes") || unit.startsWith("month")) {
                    parsed = refDate.plusMonths(amount);
                } else if (unit.startsWith("ann") || unit.startsWith("year")) {
                    parsed = refDate.plusYears(amount);
                }
                if (parsed != null) {
                    return new DateExtraction(parsed, removeSpan(text, mRel.start(), mRel.end()));
                }
            }
        }
        return null;
    }

    private static int normalizeYear(int year) {
        return (year >= 0 && year < 100) ? (2000 + year) : year;
    }

    @Nullable
    private static LocalDate safeDate(int year, int month, int day) {
        if (year < 2000 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) {
            return null;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static final class LocationExtraction {
        @Nullable
        final String internalKey;
        @NonNull
        final String remaining;

        LocationExtraction(@Nullable String internalKey, @NonNull String remaining) {
            this.internalKey = internalKey;
            this.remaining = remaining;
        }
    }

    private static LocationExtraction extractLocation(String text, @Nullable List<LocationAlias> aliases) {
        if (text.isEmpty() || aliases == null || aliases.isEmpty()) {
            return new LocationExtraction(null, text);
        }
        for (LocationAlias alias : aliases) {
            if (alias == null || alias.normalizedPhrase.isEmpty()) {
                continue;
            }
            Pattern p = Pattern.compile(
                    "(?iu)(?:^|\\s)(?:(?:in\\s+the|nel|nella|nello|nell|in|al|alla|into|im|na|no)\\s+)?"
                            + Pattern.quote(alias.normalizedPhrase) + "(?=\\s|$)"
            );
            Matcher m = p.matcher(text);
            if (m.find()) {
                String rem = removeSpan(text, m.start(), m.end());
                return new LocationExtraction(alias.internalKey, rem);
            }
        }
        return new LocationExtraction(null, text);
    }

    private static final class QuantityExtraction {
        final int quantity;
        @NonNull
        final String remaining;

        QuantityExtraction(int quantity, @NonNull String remaining) {
            this.quantity = quantity;
            this.remaining = remaining;
        }
    }

    private static QuantityExtraction extractQuantity(String text) {
        if (text.isEmpty()) {
            return new QuantityExtraction(1, "");
        }
        Matcher mExplicit = EXPLICIT_QTY_PATTERN.matcher(text);
        if (mExplicit.find()) {
            String g = mExplicit.group(1) != null ? mExplicit.group(1) : mExplicit.group(2);
            int qty = parseInt(g);
            if (qty > 0 && qty <= 999) {
                return new QuantityExtraction(qty, removeSpan(text, mExplicit.start(), mExplicit.end()));
            }
        }
        Matcher mLeading = LEADING_QTY_PATTERN.matcher(text);
        if (mLeading.find()) {
            int qty = parseNumberToken(mLeading.group(1));
            String rest = mLeading.group(2) != null ? mLeading.group(2).trim() : "";
            if (qty > 0 && qty <= 999 && !rest.isEmpty()) {
                return new QuantityExtraction(qty, rest);
            }
        }
        return new QuantityExtraction(1, text);
    }

    private static String cleanProductName(String text) {
        String cleaned = text.replaceAll("\\s+", " ").trim();
        String prev;
        do {
            prev = cleaned;
            cleaned = LEADING_NOISE_WORDS.matcher(cleaned).replaceFirst("").trim();
            cleaned = TRAILING_NOISE_WORDS.matcher(cleaned).replaceFirst("").trim();
        } while (!cleaned.equals(prev));

        if (cleaned.isEmpty()) {
            return "";
        }
        return cleaned.substring(0, 1).toUpperCase(Locale.getDefault()) + cleaned.substring(1);
    }

    private static String removeSpan(String text, int start, int end) {
        String left = text.substring(0, start).trim();
        String right = text.substring(end).trim();
        if (left.isEmpty()) {
            return right;
        }
        if (right.isEmpty()) {
            return left;
        }
        return left + " " + right;
    }

    private static int parseNumberToken(@Nullable String token) {
        if (token == null) {
            return -1;
        }
        String lower = token.trim().toLowerCase(Locale.ROOT);
        Integer wordVal = NUMBER_WORDS.get(lower);
        if (wordVal != null) {
            return wordVal;
        }
        return parseInt(lower);
    }

    private static int parseInt(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
