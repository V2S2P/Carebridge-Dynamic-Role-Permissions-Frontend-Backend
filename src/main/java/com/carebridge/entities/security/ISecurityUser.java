package com.carebridge.entities.security;

public interface ISecurityUser {
    boolean verifyPassword(String pw);

    void addRole(String role);

    void removeRole(String role);
}
