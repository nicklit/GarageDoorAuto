package com.garagedoor.auto.provider;

/** One controllable door. {@code id} is opaque and only meaningful to the provider that returned it. */
public final class Door {
    public final String id;
    public final String name;

    public Door(String id, String name) {
        this.id = id;
        this.name = name;
    }

    @Override
    public String toString() {
        return name;
    }
}
