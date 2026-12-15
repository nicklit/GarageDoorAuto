package com.garagedoor.auto.provider;

import java.io.IOException;

/** A failure with a message that is safe and useful to show to the user. */
public class GarageException extends IOException {
    public GarageException(String message) {
        super(message);
    }
}
