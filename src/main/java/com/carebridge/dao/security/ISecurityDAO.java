package com.carebridge.dao.security;

import com.carebridge.entities.User;
import com.carebridge.exceptions.ValidationException;

public interface ISecurityDAO {
    User getVerifiedUser(String email, String password) throws ValidationException;

    User createUser(
            String name,
            String email,
            String rawPassword,
            String displayName,
            String displayEmail,
            String displayPhone,
            String internalEmail,
            String internalPhone,
            String role
    );

    User changeRole(Long userId, String newRole);

    User getUserByEmail(String email);

    void saveTotpSecret(String email, String secret);

    void enableTotp(String email);

    void renewGracePeriod(String email);
}
