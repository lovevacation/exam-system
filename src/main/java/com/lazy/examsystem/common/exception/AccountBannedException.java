package com.lazy.examsystem.common.exception;

import lombok.NoArgsConstructor;

@NoArgsConstructor
public class AccountBannedException extends RuntimeException {
    public AccountBannedException(String message) {
        super(message);
    }
}
