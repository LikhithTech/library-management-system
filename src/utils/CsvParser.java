package utils;

import java.io.IOException;
import java.io.PushbackReader;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * Parses CSV records that may contain commas, quotes, and quoted line breaks.
 */
public final class CsvParser {
    private CsvParser() {
    }

    public static List<List<String>> parse(Reader reader) throws IOException {
        PushbackReader pushbackReader = new PushbackReader(reader, 1);
        List<List<String>> records = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;

        int character;
        while ((character = pushbackReader.read()) != -1) {
            char current = (char) character;

            if (inQuotes) {
                if (current == '"') {
                    int next = pushbackReader.read();
                    if (next == '"') {
                        field.append('"');
                    } else {
                        inQuotes = false;
                        if (next != -1) {
                            pushbackReader.unread(next);
                        }
                    }
                } else {
                    field.append(current);
                }
                continue;
            }

            if (current == '"') {
                inQuotes = true;
            } else if (current == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else if (current == '\n' || current == '\r') {
                if (current == '\r') {
                    int next = pushbackReader.read();
                    if (next != '\n' && next != -1) {
                        pushbackReader.unread(next);
                    }
                }
                fields.add(field.toString());
                field.setLength(0);
                if (!fields.isEmpty()) {
                    records.add(fields);
                }
                fields = new ArrayList<>();
            } else {
                field.append(current);
            }
        }

        if (inQuotes) {
            throw new IOException("Malformed CSV: unterminated quoted field");
        }

        if (field.length() > 0 || !fields.isEmpty()) {
            fields.add(field.toString());
            records.add(fields);
        }

        return records;
    }
}
