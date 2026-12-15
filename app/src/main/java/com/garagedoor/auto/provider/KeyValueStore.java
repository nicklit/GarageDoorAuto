package com.garagedoor.auto.provider;

/** Small persistent store a provider can use to cache things such as auth tokens across app restarts. */
public interface KeyValueStore {
    String get(String key);

    void put(String key, String value);

    /** In-memory store, for tests or when nothing should persist. */
    final class InMemory implements KeyValueStore {
        private final java.util.Map<String, String> map = new java.util.HashMap<>();

        @Override
        public synchronized String get(String key) {
            return map.get(key);
        }

        @Override
        public synchronized void put(String key, String value) {
            if (value == null) map.remove(key);
            else map.put(key, value);
        }
    }
}
