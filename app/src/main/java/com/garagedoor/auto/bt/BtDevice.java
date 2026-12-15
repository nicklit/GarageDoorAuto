package com.garagedoor.auto.bt;

/** A Bluetooth device as the car picker sees it. Plain Java so the picking logic is JVM-testable. */
public final class BtDevice {
    public final String name;
    public final String address;
    /** The device reports a car-audio or hands-free class (most car head units do; some don't). */
    public final boolean carLike;

    public BtDevice(String name, String address, boolean carLike) {
        this.address = address == null ? "" : address;
        this.name = name == null || name.trim().isEmpty() ? this.address : name.trim();
        this.carLike = carLike;
    }

    /** Text for a list row: the name, marked when it looks like a car. */
    public String label() {
        return carLike ? name + "  (car)" : name;
    }
}
