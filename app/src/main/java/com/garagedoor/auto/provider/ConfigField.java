package com.garagedoor.auto.provider;

/** A setting the user must enter for a provider (shown as a text field in the setup screen). */
public final class ConfigField {
    public final String key;
    public final String label;
    public final String hint;
    public final boolean secret;
    public final boolean optional;
    public final String defaultValue;

    public ConfigField(String key, String label, String hint, boolean secret, boolean optional, String defaultValue) {
        this.key = key;
        this.label = label;
        this.hint = hint;
        this.secret = secret;
        this.optional = optional;
        this.defaultValue = defaultValue;
    }

    static ConfigField required(String key, String label, String hint) {
        return new ConfigField(key, label, hint, false, false, "");
    }

    static ConfigField secret(String key, String label, String hint) {
        return new ConfigField(key, label, hint, true, false, "");
    }
}
