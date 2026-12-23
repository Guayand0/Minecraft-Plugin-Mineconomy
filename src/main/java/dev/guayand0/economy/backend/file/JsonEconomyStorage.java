package dev.guayand0.economy.backend.file;

import java.math.BigDecimal;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.guayand0.economy.backend.StorageBackend;
import dev.guayand0.economy.type.StorageType;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.Reader;
import java.io.Writer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

public class JsonEconomyStorage extends AbstractFileEconomyStorage<JsonObject> {

    private final Gson gson = new Gson();

    public JsonEconomyStorage(Plugin plugin) {
        super(plugin);
    }

    @Override
    public StorageType getType() {
        return StorageType.JSON;
    }

    @Override
    protected BigDecimal doGetBalance(UUID uuid) {
        File file = getAccountFile(uuid);
        if (!file.exists()) {
            doSetBalance(uuid, BigDecimal.ZERO);
            return BigDecimal.ZERO;
        }

        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            JsonObject jsonObject = new JsonParser().parse(reader).getAsJsonObject();
            return jsonObject.has(BALANCE_PATH) ? jsonObject.get(BALANCE_PATH).getAsBigDecimal() : BigDecimal.ZERO;
        } catch (Exception exception) {
            throw new RuntimeException("Could not read player economy file: " + file.getName(), exception);
        }
    }

    @Override
    protected void doSetBalance(UUID uuid, BigDecimal amount) {
        File file = getAccountFile(uuid);
        JsonObject jsonObject = readJsonObject(file);
        jsonObject.addProperty(BALANCE_PATH, amount);

        saveDocument(file, jsonObject);
    }

    @Override
    protected void doUpdatePlayerName(UUID uuid, String playerName) {
        File file = getAccountFile(uuid);
        JsonObject jsonObject = readJsonObject(file);
        jsonObject.addProperty(PLAYER_NAME_PATH, playerName);

        saveDocument(file, jsonObject);
    }

    @Override
    protected String getFileExtension() {
        return ".json";
    }

    @Override
    protected StorageBackend.AccountBalance readAccountBalance(File file, UUID uuid) {
        JsonObject jsonObject = readJsonObject(file);
        String playerName = jsonObject.has(PLAYER_NAME_PATH) ? jsonObject.get(PLAYER_NAME_PATH).getAsString() : null;
        BigDecimal balance = jsonObject.has(BALANCE_PATH) ? jsonObject.get(BALANCE_PATH).getAsBigDecimal() : BigDecimal.ZERO;
        return new AccountBalance(uuid, playerName, balance);
    }

    private JsonObject readJsonObject(File file) {
        if (!file.exists()) {
            return new JsonObject();
        }

        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        } catch (Exception exception) {
            throw new RuntimeException("Could not read player economy file: " + file.getName(), exception);
        }
    }

    @Override
    protected JsonObject readDocument(File file) {
        return readJsonObject(file);
    }

    @Override
    protected BigDecimal documentBalance(JsonObject document) {
        return document.has(BALANCE_PATH) ? document.get(BALANCE_PATH).getAsBigDecimal() : BigDecimal.ZERO;
    }

    @Override
    protected void setDocumentBalance(JsonObject document, BigDecimal balance) {
        document.addProperty(BALANCE_PATH, balance);
    }

    @Override
    protected void saveDocument(File file, JsonObject document) {
        try (Writer writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            gson.toJson(document, writer);
        } catch (IOException exception) {
            throw new RuntimeException("Could not save player economy file: " + file.getName(), exception);
        }
    }
}
