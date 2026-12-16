package com.example.template.shared.error;

import org.springframework.http.HttpStatus;

/**
 * The closed set of business errors. Clients and tests key on the stable code and status,
 * never on message text.
 */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request validation failed"),
    UNSUPPORTED_API_VERSION(HttpStatus.BAD_REQUEST, "Unsupported or malformed API version"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication is required"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid credentials"),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "Invalid or expired token"),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Invalid or expired refresh token"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Access denied"),
    ORIGIN_NOT_ALLOWED(HttpStatus.FORBIDDEN, "Request origin is not allowed"),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "User not found"),
    VAULT_NOT_FOUND(HttpStatus.NOT_FOUND, "Vault not found"),
    FOLDER_NOT_FOUND(HttpStatus.NOT_FOUND, "Folder not found"),
    FOLDER_NAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "A folder with this name already exists in the vault"),
    LAST_MANAGER(HttpStatus.CONFLICT, "A vault needs at least one member with MANAGE"),
    SECRET_NOT_FOUND(HttpStatus.NOT_FOUND, "Secret not found"),
    SECRET_VERSION_NOT_FOUND(HttpStatus.NOT_FOUND, "Secret version not found"),
    GROUP_NOT_FOUND(HttpStatus.NOT_FOUND, "Group not found"),
    GROUP_NAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "A group with this name already exists"),
    GROUP_MEMBER_ALREADY_EXISTS(HttpStatus.CONFLICT, "The user is already a member of this group"),
    ACCESS_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "Access request not found"),
    ACCESS_REQUEST_ALREADY_PENDING(HttpStatus.CONFLICT, "You already asked for this access and the request is still open"),
    ACCESS_ALREADY_GRANTED(HttpStatus.CONFLICT, "You already have this access"),
    VAULT_ARCHIVED(HttpStatus.CONFLICT, "The vault is archived and read-only"),
    EMAIL_ALREADY_IN_USE(HttpStatus.CONFLICT, "Email is already in use"),
    CANNOT_MODIFY_OWN_ACCOUNT(HttpStatus.CONFLICT, "You cannot change your own role or delete your own account"),
    CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "The resource was modified concurrently — reload and retry"),
    SHARE_LINK_NOT_FOUND(HttpStatus.NOT_FOUND, "Share link not found"),
    SHARE_LINK_INVALID(HttpStatus.NOT_FOUND, "This link is invalid, expired or already used"),
    RATE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred"),
    PROJECT_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "Project creation request not found"),
    PROJECT_REQUEST_ALREADY_PENDING(HttpStatus.CONFLICT, "You already have an open request for this project name");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}