package com.garagedoor.auto.provider;

import java.io.IOException;
import java.util.List;

/**
 * A garage door backend. Implementations do blocking network calls and must not touch Android
 * APIs, so they can be unit-tested on the JVM. To add a backend: implement this interface and add
 * an entry to {@link ProviderType}.
 */
public interface GarageProvider {
    /** All doors this account / device can control. */
    List<Door> listDoors() throws IOException;

    DoorState getState(String doorId) throws IOException;

    void open(String doorId) throws IOException;

    void close(String doorId) throws IOException;
}
