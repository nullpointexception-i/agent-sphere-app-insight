package com.buukle.agent.insight.pack;

/** Raised when a pack manifest is malformed or references an unknown object type. */
public class PackValidationException extends RuntimeException {

    public PackValidationException(String message) {
        super(message);
    }
}
