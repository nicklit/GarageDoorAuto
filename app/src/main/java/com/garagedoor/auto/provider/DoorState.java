package com.garagedoor.auto.provider;

/** Backend-independent door state. Every provider maps its own status values onto these. */
public enum DoorState {
    OPEN("Open"),
    OPENING("Opening"),
    CLOSED("Closed"),
    CLOSING("Closing"),
    /** Stopped part-way or timed out: the door is not known to be closed. */
    STOPPED("Stopped"),
    UNKNOWN("Unknown");

    public final String label;

    DoorState(String label) {
        this.label = label;
    }

    /** True when the obvious next action is to close the door. */
    public boolean isOpenish() {
        return this == OPEN || this == OPENING || this == STOPPED;
    }

    /** True when the door has stopped moving. */
    public boolean isSettled() {
        return this == OPEN || this == CLOSED || this == STOPPED;
    }
}
