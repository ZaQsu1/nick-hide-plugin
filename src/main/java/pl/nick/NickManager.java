package pl.nick;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NickManager {

    public static final String HIDDEN_NAME = "???";

    private final Nick plugin;
    private final File file;
    private final FileConfiguration config;

    private final Map<UUID, String> nicks = new ConcurrentHashMap<>();
    private final Set<UUID> hidden = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> realNames = new ConcurrentHashMap<>();

    private final Map<UUID, Map<UUID, UUID>> clientEntries = new ConcurrentHashMap<>();

    private String salt;

    public NickManager(Nick plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");

        if (!file.exists()) {
            plugin.getDataFolder().mkdirs();
            try {
                file.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Failed to create data.yml: " + e.getMessage());
            }
        }

        this.config = YamlConfiguration.loadConfiguration(file);
        load();
    }

    private void load() {
        if (config.isConfigurationSection("nicks")) {
            for (String key : config.getConfigurationSection("nicks").getKeys(false)) {
                String value = config.getString("nicks." + key);
                if (value != null) {
                    nicks.put(UUID.fromString(key), value);
                }
            }
        }

        for (String key : config.getStringList("hidden")) {
            hidden.add(UUID.fromString(key));
        }

        salt = config.getString("salt");
        if (salt == null || salt.isEmpty()) {
            salt = UUID.randomUUID() + ":" + UUID.randomUUID();
            save();
        }
    }

    public synchronized void save() {
        config.set("salt", salt);
        config.set("nicks", null);

        for (Map.Entry<UUID, String> entry : new HashMap<>(nicks).entrySet()) {
            config.set("nicks." + entry.getKey(), entry.getValue());
        }

        config.set("hidden", new HashSet<>(hidden).stream().map(UUID::toString).toList());

        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save data.yml: " + e.getMessage());
        }
    }

    public void setNick(UUID uuid, String nick) {
        if (nick == null) {
            nicks.remove(uuid);
        } else {
            nicks.put(uuid, nick);
        }
        save();
    }

    public String getNick(UUID uuid) {
        return nicks.get(uuid);
    }

    public void setHidden(UUID uuid, boolean value) {
        if (value) {
            hidden.add(uuid);
        } else {
            hidden.remove(uuid);
        }
        save();
    }

    public boolean isHidden(UUID uuid) {
        return hidden.contains(uuid);
    }

    public boolean isDisguised(UUID uuid) {
        return hidden.contains(uuid) || nicks.containsKey(uuid);
    }

    public boolean hasDisguised() {
        return !hidden.isEmpty() || !nicks.isEmpty();
    }

    public String displayFor(UUID uuid, String realName) {
        if (hidden.contains(uuid)) {
            return HIDDEN_NAME;
        }
        String nick = nicks.get(uuid);
        return nick != null ? nick : realName;
    }

    public String getDisplay(Player player) {
        return displayFor(player.getUniqueId(), player.getName());
    }

    public UUID fakeUuid(UUID real) {
        return UUID.nameUUIDFromBytes((salt + ":" + real).getBytes(StandardCharsets.UTF_8));
    }

    public UUID wireId(UUID real) {
        return isDisguised(real) ? fakeUuid(real) : real;
    }

    public UUID realFromFake(UUID fake) {
        for (UUID real : hidden) {
            if (fakeUuid(real).equals(fake)) {
                return real;
            }
        }
        for (UUID real : nicks.keySet()) {
            if (fakeUuid(real).equals(fake)) {
                return real;
            }
        }
        return null;
    }

    public void rememberName(UUID uuid, String name) {
        if (uuid != null && name != null && !name.isEmpty()) {
            realNames.put(uuid, name);
        }
    }

    public String realName(UUID uuid) {
        return realNames.get(uuid);
    }

    public boolean isRealName(String name) {
        for (String real : realNames.values()) {
            if (real.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    public Map<String, String> disguisedNames() {
        Map<String, String> result = new HashMap<>();
        for (Map.Entry<UUID, String> entry : realNames.entrySet()) {
            UUID uuid = entry.getKey();
            if (isDisguised(uuid)) {
                result.put(entry.getValue(), displayFor(uuid, entry.getValue()));
            }
        }
        return result;
    }

    public Set<UUID> disguisedUuids() {
        Set<UUID> result = new HashSet<>(hidden);
        result.addAll(nicks.keySet());
        return result;
    }

    public void trackEntry(UUID viewer, UUID entryId, UUID realOwner) {
        if (viewer != null) {
            clientEntries.computeIfAbsent(viewer, k -> new ConcurrentHashMap<>()).put(entryId, realOwner);
        }
    }

    public void untrackEntry(UUID viewer, UUID entryId) {
        if (viewer == null) {
            return;
        }
        Map<UUID, UUID> entries = clientEntries.get(viewer);
        if (entries != null) {
            entries.remove(entryId);
        }
    }

    public void forgetViewer(UUID viewer) {
        clientEntries.remove(viewer);
    }

    public List<UUID> staleEntries(UUID viewer, UUID realOwner, UUID currentWireId) {
        List<UUID> result = new ArrayList<>();
        Map<UUID, UUID> entries = clientEntries.get(viewer);
        if (entries == null) {
            return result;
        }
        for (Map.Entry<UUID, UUID> entry : entries.entrySet()) {
            if (entry.getValue().equals(realOwner) && !entry.getKey().equals(currentWireId)) {
                result.add(entry.getKey());
            }
        }
        return result;
    }

    public Map<String, String> nickToRealNames() {
        Map<String, String> result = new HashMap<>();
        for (Map.Entry<UUID, String> entry : nicks.entrySet()) {
            String real = realNames.get(entry.getKey());
            if (real != null && !hidden.contains(entry.getKey())) {
                result.put(entry.getValue().toLowerCase(Locale.ROOT), real);
            }
        }
        return result;
    }
}
