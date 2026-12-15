package com.garagedoor.auto;

import android.content.Context;
import android.content.SharedPreferences;

import com.garagedoor.auto.provider.ConfigField;
import com.garagedoor.auto.provider.KeyValueStore;
import com.garagedoor.auto.provider.ProviderType;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Everything the app persists: chosen backend + its fields, selected door, the Bluetooth device
 * that triggers the notification, and provider caches (e.g. auth tokens).
 * Stored in app-private SharedPreferences.
 */
public final class Settings implements KeyValueStore {
    private static final String PREFS_NAME = "garage_door_prefs";
    private static final String K_PROVIDER = "provider";
    private static final String K_DOOR_ID = "door_id";
    private static final String K_DOOR_NAME = "door_name";
    private static final String K_BT_ADDRESS = "bt_device_address";
    private static final String K_BT_NAME = "bt_device_name";
    private static final String K_CAR_PROMPT_SHOWN = "car_prompt_shown";
    static final String CACHE_PREFIX = "cache.";

    private final SharedPreferences prefs;

    public Settings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        migrateLegacy();
    }

    /** Version 1 stored only Aladdin "username"/"password" keys; carry them over. */
    private void migrateLegacy() {
        if (prefs.contains(K_PROVIDER) || !prefs.contains("username")) return;
        prefs.edit()
                .putString(K_PROVIDER, ProviderType.ALADDIN_CONNECT.name())
                .putString(fieldKey(ProviderType.ALADDIN_CONNECT, "email"), prefs.getString("username", ""))
                .putString(fieldKey(ProviderType.ALADDIN_CONNECT, "password"), prefs.getString("password", ""))
                .remove("username")
                .remove("password")
                .apply();
    }

    public ProviderType getProviderType() {
        return ProviderType.fromName(prefs.getString(K_PROVIDER, ""));
    }

    public Map<String, String> getConfig(ProviderType type) {
        Map<String, String> config = new HashMap<>();
        for (ConfigField f : type.fields) {
            config.put(f.key, prefs.getString(fieldKey(type, f.key), f.defaultValue));
        }
        return config;
    }

    /** Saves the backend choice and its fields; clears the door choice if anything changed. */
    public void saveProvider(ProviderType type, Map<String, String> config) {
        boolean changed = type != getProviderType() || !config.equals(getConfig(type));
        SharedPreferences.Editor e = prefs.edit().putString(K_PROVIDER, type.name());
        for (ConfigField f : type.fields) {
            String v = config.get(f.key);
            e.putString(fieldKey(type, f.key), v == null ? "" : v.trim());
        }
        if (changed) e.remove(K_DOOR_ID).remove(K_DOOR_NAME);
        e.apply();
    }

    public boolean isConfigured() {
        ProviderType type = getProviderType();
        return type != null && type.isComplete(getConfig(type));
    }

    public String getDoorId() {
        return prefs.getString(K_DOOR_ID, "");
    }

    public String getDoorName() {
        return prefs.getString(K_DOOR_NAME, "Garage Door");
    }

    public void saveDoor(String id, String name) {
        prefs.edit().putString(K_DOOR_ID, id).putString(K_DOOR_NAME, name).apply();
    }

    public String getBluetoothDeviceAddress() {
        return prefs.getString(K_BT_ADDRESS, "");
    }

    public String getBluetoothDeviceName() {
        return prefs.getString(K_BT_NAME, "");
    }

    public void saveBluetoothDevice(String address, String name) {
        prefs.edit().putString(K_BT_ADDRESS, address).putString(K_BT_NAME, name).apply();
    }

    /** True once the first-run "set up your car now?" prompt was shown (it is only shown once). */
    public boolean isCarPromptShown() {
        return prefs.getBoolean(K_CAR_PROMPT_SHOWN, false);
    }

    public void setCarPromptShown() {
        prefs.edit().putBoolean(K_CAR_PROMPT_SHOWN, true).apply();
    }

    /** Listen for any change, used to rebuild the provider when the setup changes. */
    public void registerListener(SharedPreferences.OnSharedPreferenceChangeListener l) {
        prefs.registerOnSharedPreferenceChangeListener(l);
    }

    @Override
    public String get(String key) {
        return prefs.getString(CACHE_PREFIX + key, null);
    }

    @Override
    public void put(String key, String value) {
        if (value == null) prefs.edit().remove(CACHE_PREFIX + key).apply();
        else prefs.edit().putString(CACHE_PREFIX + key, value).apply();
    }

    private static String fieldKey(ProviderType type, String key) {
        return type.name().toLowerCase(Locale.ROOT) + "." + key;
    }
}
