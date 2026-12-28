package eu.frigo.dispensa.data.backup;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java codec for external CSV pantry import/export.
 * Enforces size and row limits and performs full pre-import validation before any DB writes occur.
 */
public final class CsvPantryCodec {
    public static final long MAX_FILE_BYTES = 5L * 1024L * 1024L; // 5 MB
    public static final int MAX_ROWS = 5_000;
    public static final String EXPORT_HEADER = "pantry;name;expiry;quantity;location;barcode;notes";
    private static final String UTF8_BOM = "\uFEFF";

    private CsvPantryCodec() {
    }

    public enum FatalError {
        NONE,
        FILE_TOO_LARGE,
        EMPTY_FILE,
        MISSING_NAME_COLUMN,
        TOO_MANY_ROWS
    }

    public enum RowErrorType {
        MISSING_NAME,
        INVALID_EXPIRY,
        INVALID_QUANTITY
    }

    public static class CsvRow {
        public final int lineNumber;
        public final String pantry;
        public final String name;
        public final Long expiryTimestampMs;
        public final int quantity;
        public final String location;
        public final String barcode;
        public final String notes;

        public CsvRow(
                int lineNumber,
                String pantry,
                String name,
                Long expiryTimestampMs,
                int quantity,
                String location,
                String barcode,
                String notes
        ) {
            this.lineNumber = lineNumber;
            this.pantry = pantry;
            this.name = name;
            this.expiryTimestampMs = expiryTimestampMs;
            this.quantity = quantity;
            this.location = location;
            this.barcode = barcode;
            this.notes = notes;
        }
    }

    public static class RowError {
        public final int lineNumber;
        public final RowErrorType type;
        public final String rawValue;

        public RowError(int lineNumber, RowErrorType type, String rawValue) {
            this.lineNumber = lineNumber;
            this.type = type;
            this.rawValue = rawValue;
        }
    }

    public static class ParseResult {
        public final FatalError fatalError;
        public final List<CsvRow> validRows;
        public final List<RowError> rowErrors;

        public ParseResult(FatalError fatalError, List<CsvRow> validRows, List<RowError> rowErrors) {
            this.fatalError = fatalError;
            this.validRows = validRows;
            this.rowErrors = rowErrors;
        }

        public boolean hasFatalError() {
            return fatalError != FatalError.NONE;
        }

        public boolean isFullyValid() {
            return fatalError == FatalError.NONE && rowErrors.isEmpty();
        }
    }

    public static ParseResult parseAndValidate(InputStream inputStream) throws IOException {
        return parseAndValidate(inputStream, MAX_FILE_BYTES, MAX_ROWS);
    }

    public static ParseResult parseAndValidate(InputStream inputStream, long maxFileBytes, int maxRows) throws IOException {
        byte[] bytes = readWithLimit(inputStream, maxFileBytes);
        if (bytes == null) {
            return new ParseResult(FatalError.FILE_TOO_LARGE, new ArrayList<>(), new ArrayList<>());
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith(UTF8_BOM)) {
            text = text.substring(1);
        }
        if (text.trim().isEmpty()) {
            return new ParseResult(FatalError.EMPTY_FILE, new ArrayList<>(), new ArrayList<>());
        }

        List<String> headerLines = readFirstNonEmptyLogicalLine(text);
        if (headerLines.isEmpty()) {
            return new ParseResult(FatalError.EMPTY_FILE, new ArrayList<>(), new ArrayList<>());
        }
        char delimiter = detectDelimiter(headerLines.get(0));

        List<ParsedLine> logicalLines = parseCsvRecords(text, delimiter);
        int headerIndex = -1;
        for (int i = 0; i < logicalLines.size(); i++) {
            if (!isBlankRecord(logicalLines.get(i).fields)) {
                headerIndex = i;
                break;
            }
        }
        if (headerIndex < 0) {
            return new ParseResult(FatalError.EMPTY_FILE, new ArrayList<>(), new ArrayList<>());
        }

        Map<String, Integer> colMap = buildHeaderMap(logicalLines.get(headerIndex).fields);
        Integer nameIdx = colMap.get("name");
        if (nameIdx == null) {
            return new ParseResult(FatalError.MISSING_NAME_COLUMN, new ArrayList<>(), new ArrayList<>());
        }

        List<CsvRow> validRows = new ArrayList<>();
        List<RowError> rowErrors = new ArrayList<>();
        int dataRowCount = 0;

        for (int i = headerIndex + 1; i < logicalLines.size(); i++) {
            ParsedLine line = logicalLines.get(i);
            if (isBlankRecord(line.fields)) {
                continue;
            }
            dataRowCount++;
            if (dataRowCount > maxRows) {
                return new ParseResult(FatalError.TOO_MANY_ROWS, new ArrayList<>(), new ArrayList<>());
            }

            String name = getField(line.fields, nameIdx);
            if (name.isEmpty()) {
                rowErrors.add(new RowError(line.lineNumber, RowErrorType.MISSING_NAME, ""));
                continue;
            }

            String pantry = getField(line.fields, colMap.get("pantry"));
            String expiryRaw = getField(line.fields, colMap.get("expiry"));
            String qtyRaw = getField(line.fields, colMap.get("quantity"));
            String location = getField(line.fields, colMap.get("location"));
            String barcode = getField(line.fields, colMap.get("barcode"));
            String notes = getField(line.fields, colMap.get("notes"));

            boolean rowInvalid = false;
            Long expiryTs = null;
            if (!expiryRaw.isEmpty()) {
                expiryTs = parseDateStrict(expiryRaw);
                if (expiryTs == null) {
                    rowErrors.add(new RowError(line.lineNumber, RowErrorType.INVALID_EXPIRY, expiryRaw));
                    rowInvalid = true;
                }
            }

            int quantity = 1;
            if (!qtyRaw.isEmpty()) {
                try {
                    quantity = Integer.parseInt(qtyRaw);
                    if (quantity <= 0) {
                        rowErrors.add(new RowError(line.lineNumber, RowErrorType.INVALID_QUANTITY, qtyRaw));
                        rowInvalid = true;
                    }
                } catch (NumberFormatException e) {
                    rowErrors.add(new RowError(line.lineNumber, RowErrorType.INVALID_QUANTITY, qtyRaw));
                    rowInvalid = true;
                }
            }

            if (!rowInvalid) {
                validRows.add(new CsvRow(
                        line.lineNumber,
                        pantry.isEmpty() ? null : pantry,
                        name,
                        expiryTs,
                        quantity,
                        location.isEmpty() ? null : location,
                        barcode.isEmpty() ? null : barcode,
                        notes.isEmpty() ? null : notes
                ));
            }
        }

        return new ParseResult(FatalError.NONE, validRows, rowErrors);
    }

    public static String exportToCsv(List<CsvRow> rows, boolean includeBom) {
        StringBuilder sb = new StringBuilder();
        if (includeBom) {
            sb.append(UTF8_BOM);
        }
        sb.append(EXPORT_HEADER).append('\n');

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT);
        if (rows != null) {
            for (CsvRow row : rows) {
                if (row == null) continue;
                String expiryStr = (row.expiryTimestampMs != null && row.expiryTimestampMs > 0)
                        ? sdf.format(new Date(row.expiryTimestampMs))
                        : "";
                sb.append(escapeField(row.pantry, ';')).append(';')
                        .append(escapeField(row.name, ';')).append(';')
                        .append(escapeField(expiryStr, ';')).append(';')
                        .append(row.quantity > 0 ? row.quantity : 1).append(';')
                        .append(escapeField(row.location, ';')).append(';')
                        .append(escapeField(row.barcode, ';')).append(';')
                        .append(escapeField(row.notes, ';'))
                        .append('\n');
            }
        }
        return sb.toString();
    }

    static String escapeField(String value, char delimiter) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        boolean needsQuotes = value.indexOf(delimiter) >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    static char detectDelimiter(String headerLine) {
        int semicolons = 0;
        int commas = 0;
        boolean inQuotes = false;
        for (int i = 0; i < headerLine.length(); i++) {
            char c = headerLine.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes) {
                if (c == ';') semicolons++;
                else if (c == ',') commas++;
            }
        }
        return semicolons >= commas ? ';' : ',';
    }

    static Long parseDateStrict(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String trimmed = raw.trim();
        String pattern;
        if (trimmed.matches("\\d{2}/\\d{2}/\\d{4}")) {
            pattern = "dd/MM/yyyy";
        } else if (trimmed.matches("\\d{4}-\\d{2}-\\d{2}")) {
            pattern = "yyyy-MM-dd";
        } else {
            return null;
        }
        SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.ROOT);
        sdf.setLenient(false);
        try {
            Date date = sdf.parse(trimmed);
            if (date == null) return null;
            // Normalize to local noon to match DateConverter convention and avoid DST shifts.
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.setTime(date);
            cal.set(java.util.Calendar.HOUR_OF_DAY, 12);
            cal.set(java.util.Calendar.MINUTE, 0);
            cal.set(java.util.Calendar.SECOND, 0);
            cal.set(java.util.Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        } catch (ParseException e) {
            return null;
        }
    }

    private static byte[] readWithLimit(InputStream in, long maxBytes) throws IOException {
        if (in == null) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static Map<String, Integer> buildHeaderMap(List<String> headers) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String normalized = headers.get(i).trim().toLowerCase(Locale.ROOT);
            switch (normalized) {
                case "pantry":
                case "dispensa":
                    map.putIfAbsent("pantry", i);
                    break;
                case "name":
                case "nome":
                case "product":
                case "prodotto":
                    map.putIfAbsent("name", i);
                    break;
                case "expiry":
                case "scadenza":
                case "expiry_date":
                case "exp":
                    map.putIfAbsent("expiry", i);
                    break;
                case "quantity":
                case "quantita":
                case "quantità":
                case "qty":
                    map.putIfAbsent("quantity", i);
                    break;
                case "location":
                case "posizione":
                case "storage_location":
                    map.putIfAbsent("location", i);
                    break;
                case "barcode":
                case "ean":
                case "codice_barre":
                    map.putIfAbsent("barcode", i);
                    break;
                case "notes":
                case "note":
                    map.putIfAbsent("notes", i);
                    break;
                default:
                    break;
            }
        }
        return map;
    }

    private static String getField(List<String> fields, Integer idx) {
        if (idx == null || idx < 0 || idx >= fields.size()) {
            return "";
        }
        String val = fields.get(idx);
        return val != null ? val.trim() : "";
    }

    private static boolean isBlankRecord(List<String> fields) {
        if (fields == null || fields.isEmpty()) return true;
        for (String f : fields) {
            if (f != null && !f.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static List<String> readFirstNonEmptyLogicalLine(String text) {
        List<String> result = new ArrayList<>();
        String[] rawLines = text.split("\\r?\\n");
        for (String line : rawLines) {
            if (!line.trim().isEmpty()) {
                result.add(line);
                break;
            }
        }
        return result;
    }

    private static class ParsedLine {
        final int lineNumber;
        final List<String> fields;

        ParsedLine(int lineNumber, List<String> fields) {
            this.lineNumber = lineNumber;
            this.fields = fields;
        }
    }

    private static List<ParsedLine> parseCsvRecords(String text, char delimiter) {
        List<ParsedLine> records = new ArrayList<>();
        List<String> currentFields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        int lineNumber = 1;
        int recordStartLine = 1;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    if (c == '\n') lineNumber++;
                    current.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == delimiter) {
                    currentFields.add(current.toString());
                    current.setLength(0);
                } else if (c == '\r') {
                    // Handled by following \n or treated as line break
                    currentFields.add(current.toString());
                    current.setLength(0);
                    records.add(new ParsedLine(recordStartLine, currentFields));
                    currentFields = new ArrayList<>();
                    if (i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                        i++;
                    }
                    lineNumber++;
                    recordStartLine = lineNumber;
                } else if (c == '\n') {
                    currentFields.add(current.toString());
                    current.setLength(0);
                    records.add(new ParsedLine(recordStartLine, currentFields));
                    currentFields = new ArrayList<>();
                    lineNumber++;
                    recordStartLine = lineNumber;
                } else {
                    current.append(c);
                }
            }
        }

        if (current.length() > 0 || !currentFields.isEmpty()) {
            currentFields.add(current.toString());
            records.add(new ParsedLine(recordStartLine, currentFields));
        }
        return records;
    }
}
