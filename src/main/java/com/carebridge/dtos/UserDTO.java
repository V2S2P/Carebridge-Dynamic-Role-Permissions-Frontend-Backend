package com.carebridge.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserDTO {
    private Long id;
    private String name;
    private String email;
    private String role;

    private String displayName;
    private String displayEmail;
    private String displayPhone;
    private String internalEmail;
    private String internalPhone;
    private boolean isEmployed;
}
