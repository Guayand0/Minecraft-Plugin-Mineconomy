package dev.guayand0.utils;

import dev.guayand0.economy.Money;
import dev.guayand0.economy.backend.StorageBackend;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class CsvFileManager {

    private static final String HEADER = "uuid,player_name,balance";

    public List<StorageBackend.AccountBalance> readAccounts(Path file) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            List<String> header = readRecord(reader);
            if (header == null || header.isEmpty()) {
                throw new IOException("CSV header is missing");
            }
            String firstHeader = header.get(0);
            if (!firstHeader.isEmpty() && firstHeader.charAt(0) == '\uFEFF') {
                header.set(0, firstHeader.substring(1));
            }
            if (header.size() != 3
                    || !"uuid".equalsIgnoreCase(header.get(0).trim())
                    || !"player_name".equalsIgnoreCase(header.get(1).trim())
                    || !"balance".equalsIgnoreCase(header.get(2).trim())) {
                throw new IOException("CSV header must be uuid,player_name,balance");
            }

            List<StorageBackend.AccountBalance> accounts = new ArrayList<>();
            Set<UUID> uuids = new HashSet<>();
            int recordNumber = 1;
            List<String> row;
            while ((row = readRecord(reader)) != null) {
                recordNumber++;
                if (row.size() == 1 && row.get(0).trim().isEmpty()) {
                    continue;
                }
                if (row.size() != 3) {
                    throw new IOException("CSV record " + recordNumber + " must contain 3 fields");
                }

                UUID uuid;
                try {
                    uuid = UUID.fromString(row.get(0).trim());
                } catch (IllegalArgumentException exception) {
                    throw new IOException("Invalid UUID in CSV record " + recordNumber, exception);
                }
                if (!uuids.add(uuid)) {
                    throw new IOException("Duplicate UUID in CSV record " + recordNumber);
                }

                BigDecimal balance = parseBalance(row.get(2), recordNumber);
                accounts.add(new StorageBackend.AccountBalance(uuid, row.get(1), balance));
            }
            return accounts;
        }
    }

    public void writeAccounts(Path file, List<StorageBackend.AccountBalance> accounts) throws IOException {
        Path outputFile = file.toAbsolutePath().normalize();
        Path parent = outputFile.getParent();
        if (parent == null) {
            throw new IOException("CSV output path has no parent directory");
        }
        Files.createDirectories(parent);

        Path temporaryFile = Files.createTempFile(parent, ".mineconomy-csv-", ".tmp");
        boolean moved = false;
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(
                    temporaryFile,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING
            )) {
                writer.write(HEADER);
                writer.newLine();
                for (StorageBackend.AccountBalance account : accounts) {
                    writer.write(account.getUuid().toString());
                    writer.write(',');
                    writeQuotedField(writer, account.getPlayerName());
                    writer.write(',');
                    writer.write(account.getBalance().toPlainString());
                    writer.newLine();
                }
            }

            try {
                Files.move(temporaryFile, outputFile, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryFile, outputFile);
            }
            moved = true;
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporaryFile);
            }
        }
    }

    private List<String> readRecord(BufferedReader reader) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean afterQuote = false;
        boolean recordStarted = false;

        int nextCharacter;
        while ((nextCharacter = reader.read()) != -1) {
            char character = (char) nextCharacter;

            if (inQuotes) {
                if (character == '"') {
                    reader.mark(1);
                    int followingCharacter = reader.read();
                    if (followingCharacter == '"') {
                        field.append('"');
                    } else {
                        inQuotes = false;
                        afterQuote = true;
                        if (followingCharacter != -1) {
                            reader.reset();
                        }
                    }
                } else {
                    field.append(character);
                }
                recordStarted = true;
                continue;
            }

            if (afterQuote) {
                if (character == ',') {
                    fields.add(field.toString());
                    field.setLength(0);
                    afterQuote = false;
                    recordStarted = true;
                } else if (character == '\n' || character == '\r') {
                    fields.add(field.toString());
                    consumeLineFeedAfterCarriageReturn(reader, character);
                    return fields;
                } else {
                    throw new IOException("Unexpected character after a quoted CSV field");
                }
                continue;
            }

            if (character == '"') {
                if (field.length() != 0) {
                    throw new IOException("Unexpected quote in an unquoted CSV field");
                }
                inQuotes = true;
                recordStarted = true;
            } else if (character == ',') {
                fields.add(field.toString());
                field.setLength(0);
                recordStarted = true;
            } else if (character == '\n' || character == '\r') {
                fields.add(field.toString());
                consumeLineFeedAfterCarriageReturn(reader, character);
                return fields;
            } else {
                field.append(character);
                recordStarted = true;
            }
        }

        if (inQuotes) {
            throw new IOException("Unclosed quoted CSV field");
        }
        if (afterQuote || !fields.isEmpty() || field.length() > 0 || recordStarted) {
            fields.add(field.toString());
            return fields;
        }
        return null;
    }

    private void consumeLineFeedAfterCarriageReturn(BufferedReader reader, char character) throws IOException {
        if (character != '\r') {
            return;
        }
        reader.mark(1);
        int followingCharacter = reader.read();
        if (followingCharacter != '\n' && followingCharacter != -1) {
            reader.reset();
        }
    }

    private BigDecimal parseBalance(String value, int recordNumber) throws IOException {
        BigDecimal balance;
        try {
            balance = new BigDecimal(value.trim());
        } catch (NumberFormatException exception) {
            throw new IOException("Invalid balance in CSV record " + recordNumber, exception);
        }
        if (!Money.isValid(balance)) {
            throw new IOException("Balance outside supported range in CSV record " + recordNumber);
        }
        return Money.requireValid(balance);
    }

    private void writeQuotedField(BufferedWriter writer, String value) throws IOException {
        writer.write('"');
        if (value != null) {
            for (int index = 0; index < value.length(); index++) {
                char character = value.charAt(index);
                if (character == '"') {
                    writer.write("\"\"");
                } else {
                    writer.write(character);
                }
            }
        }
        writer.write('"');
    }
}
