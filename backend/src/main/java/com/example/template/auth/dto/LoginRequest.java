package com.example.template.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Size(max = 128) String password) {

    /** Never prints the password. */
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}