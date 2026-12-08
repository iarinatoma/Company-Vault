package com.example.template.access.model;

/** Where an access request stands: open, or decided by a manager, or taken back by the requester. */
public enum AccessRequestStatus {
    PENDING,
    APPROVED,
    DENIED,
    WITHDRAWN
}
