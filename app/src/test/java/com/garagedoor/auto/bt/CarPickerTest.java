package com.garagedoor.auto.bt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class CarPickerTest {
    private static final BtDevice CAR = new BtDevice("Uconnect", "AA:00", true);
    private static final BtDevice WATCH = new BtDevice("Galaxy Watch", "BB:00", false);
    private static final BtDevice BUDS = new BtDevice("buds", "CC:00", false);

    @Test
    public void nothingConnected() {
        assertEquals(CarPicker.Outcome.NONE, CarPicker.outcome(Collections.emptyList()));
        assertEquals(CarPicker.Outcome.NONE, CarPicker.outcome(null));
    }

    @Test
    public void carSeenOnTwoProfilesIsStillOneDevice() {
        BtDevice sameCarAsMedia = new BtDevice("Uconnect", "AA:00", false);
        assertEquals(CarPicker.Outcome.SINGLE, CarPicker.outcome(Arrays.asList(sameCarAsMedia, CAR)));
        List<BtDevice> one = CarPicker.sorted(Arrays.asList(sameCarAsMedia, CAR));
        assertEquals(1, one.size());
        assertTrue("car-like view wins", one.get(0).carLike);
    }

    @Test
    public void severalConnectedListsCarsFirstThenByName() {
        assertEquals(CarPicker.Outcome.CHOOSE, CarPicker.outcome(Arrays.asList(WATCH, CAR, BUDS)));
        List<BtDevice> sorted = CarPicker.sorted(Arrays.asList(WATCH, BUDS, CAR));
        assertEquals(Arrays.asList(CAR, BUDS, WATCH), sorted);
    }

    @Test
    public void unnamedDeviceFallsBackToAddressAndCarsAreMarked() {
        assertEquals("DD:00", new BtDevice(null, "DD:00", false).label());
        assertEquals("Uconnect  (car)", CAR.label());
    }
}
