package com.garagedoor.auto.provider;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import okhttp3.OkHttpClient;

/** The registry of supported backends: what the setup screen shows and how each one is built. */
public enum ProviderType {
    ALADDIN_CONNECT("Aladdin Connect (Genie / Overhead Door)",
            "Uses your Aladdin Connect app account (cloud).",
            ConfigField.required("email", "Email", "you@example.com"),
            ConfigField.secret("password", "Password", "Aladdin Connect password"),
            ConfigField.required("client_id", "App client ID", "Aladdin app's Cognito client ID (see README)"),
            ConfigField.secret("client_secret", "App client secret", "Aladdin app's Cognito client secret")) {
        @Override
        public GarageProvider create(Map<String, String> c, OkHttpClient http, KeyValueStore cache) {
            return new AladdinConnectProvider(c.get("email"), c.get("password"), c.get("client_id"),
                    c.get("client_secret"), http, cache);
        }
    },

    HOME_ASSISTANT("Home Assistant",
            "Any garage door Home Assistant can control (ratgdo, Meross, Tailwind, Shelly, ...).",
            ConfigField.required("url", "Home Assistant URL", "http://homeassistant.local:8123"),
            ConfigField.secret("token", "Long-lived access token", "Profile → Security → create token")) {
        @Override
        public GarageProvider create(Map<String, String> c, OkHttpClient http, KeyValueStore cache)
                throws GarageException {
            return new HomeAssistantProvider(c.get("url"), c.get("token"), http);
        }
    },

    ESPHOME("ESPHome / ratgdo (local, fastest)",
            "Talks straight to an ESPHome garage controller on your Wi-Fi; no cloud involved.",
            ConfigField.required("url", "Device address", "http://ratgdo.local or 192.168.1.50"),
            new ConfigField("doors", "Door name(s)", "Comma-separated, as shown on the device's web page",
                    false, false, "Door"),
            new ConfigField("username", "Web server username", "Only if web_server auth is set", false, true, ""),
            new ConfigField("password", "Web server password", "Only if web_server auth is set", true, true, "")) {
        @Override
        public GarageProvider create(Map<String, String> c, OkHttpClient http, KeyValueStore cache)
                throws GarageException {
            return new EsphomeProvider(c.get("url"), c.get("doors"), c.get("username"), c.get("password"), http);
        }
    };

    public final String displayName;
    public final String description;
    public final List<ConfigField> fields;

    ProviderType(String displayName, String description, ConfigField... fields) {
        this.displayName = displayName;
        this.description = description;
        this.fields = Collections.unmodifiableList(Arrays.asList(fields));
    }

    public abstract GarageProvider create(Map<String, String> config, OkHttpClient http, KeyValueStore cache)
            throws GarageException;

    /** True when every non-optional field has a value. */
    public boolean isComplete(Map<String, String> config) {
        for (ConfigField f : fields) {
            String v = config.get(f.key);
            if (!f.optional && (v == null || v.trim().isEmpty())) return false;
        }
        return true;
    }

    public static ProviderType fromName(String name) {
        for (ProviderType t : values()) if (t.name().equals(name)) return t;
        return null;
    }
}
