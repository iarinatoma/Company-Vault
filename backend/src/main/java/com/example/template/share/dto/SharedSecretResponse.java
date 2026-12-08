package com.example.template.share.dto;

import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.model.SecretType;
import java.time.Instant;

/** What someone with the link sees: the secret's name, type, value and fields, and what is left. */
public record SharedSecretResponse(
        String name, SecretType type, String value, SecretFields fields, Instant expiresAt, int remainingViews) {

    @Override
    public String toString() {
        return "SharedSecretResponse[name=" + name + ", type=" + type + ", value=***, fields=***, expiresAt="
                + expiresAt + ", remainingViews=" + remainingViews + "]";
    }
}