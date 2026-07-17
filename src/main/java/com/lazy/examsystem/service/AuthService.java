package com.lazy.examsystem.service;

/**
 * @author lazyman
 *
 */
public interface AuthService {
    String login(String username, String password);

    void logout(Long accountId);
}
