package com.garagedoor.auto.bt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Decides what "I'm in my car now" does with the devices connected at that moment. */
public final class CarPicker {
    public enum Outcome {
        /** Nothing connected: explain and offer retry / full list. */
        NONE,
        /** Exactly one connected: pick it automatically. */
        SINGLE,
        /** Several connected (car + watch, ...): let the user choose among them only. */
        CHOOSE
    }

    private static final Comparator<BtDevice> ORDER = Comparator
            .comparing((BtDevice d) -> !d.carLike) // cars first
            .thenComparing(d -> d.name.toLowerCase(Locale.ROOT))
            .thenComparing(d -> d.address);

    private CarPicker() {}

    public static Outcome outcome(Collection<BtDevice> connected) {
        int n = distinct(connected).size();
        if (n == 0) return Outcome.NONE;
        return n == 1 ? Outcome.SINGLE : Outcome.CHOOSE;
    }

    /** Distinct by address (a car usually shows up on both the call and the media profile), cars first. */
    public static List<BtDevice> sorted(Collection<BtDevice> devices) {
        List<BtDevice> list = distinct(devices);
        list.sort(ORDER);
        return list;
    }

    private static List<BtDevice> distinct(Collection<BtDevice> devices) {
        Map<String, BtDevice> byAddress = new LinkedHashMap<>();
        if (devices != null) {
            for (BtDevice d : devices) {
                BtDevice prev = byAddress.get(d.address);
                // Keep the car-like view of a device if any profile reported one.
                if (prev == null || (!prev.carLike && d.carLike)) byAddress.put(d.address, d);
            }
        }
        return new ArrayList<>(byAddress.values());
    }
}
