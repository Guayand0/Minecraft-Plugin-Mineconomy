package dev.guayand0.economy.type;

import dev.guayand0.utils.PlayerUtils;
import java.util.Locale;

public enum StorageType {
    YAML,
    JSON,
    SQLITE,
    MYSQL;

    public static StorageType fromConfig(String rawType) {
        StorageType type;
        try {
            type = StorageType.valueOf(rawType.trim().toUpperCase(Locale.ROOT));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid storage type: " + rawType, exception);
        }
        return type == JSON && PlayerUtils.isMinecraft1710() ? SQLITE : type;
    }
}
