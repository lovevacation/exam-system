package com.lazy.examsystem.common.exception;

import lombok.NoArgsConstructor;

@NoArgsConstructor
public class IllegalArgsException extends RuntimeException {
    public IllegalArgsException(String message) {
        super(message);
    }
}