package com.example.template.share.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The token from the link, sent in the request body (never in the URL). */
public record RedeemShareLinkRequest(@NotBlank @Size(max = 100) String token) {

    @Override
    public String toString() {
        return "RedeemShareLinkRequest[token=***]";
    }
}