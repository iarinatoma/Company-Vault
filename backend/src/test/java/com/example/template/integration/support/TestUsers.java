package com.example.template.integration.support;

import java.util.UUID;

/**
 * Mirrors the YAML fixtures under {@code datasets/}. Every value here exists in exactly one
 * dataset — fixtures are per test class, never shared, so classes cannot break each other.
 * The catalog stays complete (both id and email of every row) even where a constant has no
 * caller yet, so new tests never fall back to literals.
 */
@SuppressWarnings("unused")
public final class TestUsers {

    /** Raw password behind every fixture {@code password_hash}. */
    public static final String PASSWORD = "Password123!";

    // datasets/auth-users.yml
    public static final UUID AUTH_USER_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    public static final String AUTH_USER_EMAIL = "auth-user@test.local";
    public static final UUID AUTH_2FA_USER_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    public static final String AUTH_2FA_USER_EMAIL = "auth-2fa@test.local";
    public static final UUID AUTH_LOCKED_USER_ID = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");
    public static final String AUTH_LOCKED_USER_EMAIL = "auth-locked@test.local";

    // datasets/share-links.yml
    public static final UUID SHARE_MANAGER_ID = UUID.fromString("c1c1c1c1-0000-0000-0000-000000000001");
    public static final String SHARE_MANAGER_EMAIL = "share-manager@test.local";
    public static final UUID SHARE_READER_ID = UUID.fromString("c1c1c1c1-0000-0000-0000-000000000002");
    public static final String SHARE_READER_EMAIL = "share-reader@test.local";
    public static final UUID SHARE_OUTSIDER_ID = UUID.fromString("c1c1c1c1-0000-0000-0000-000000000003");
    public static final String SHARE_OUTSIDER_EMAIL = "share-outsider@test.local";
    /** The vault the manager holds MANAGE and the reader READ on. */
    public static final UUID SHARE_VAULT_ID = UUID.fromString("c2c2c2c2-0000-0000-0000-000000000001");

    // datasets/user-users.yml
    public static final UUID ADMIN_ID = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
    public static final String ADMIN_EMAIL = "users-admin@test.local";
    public static final UUID USER_A_ID = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    public static final String USER_A_EMAIL = "users-a@test.local";
    public static final UUID USER_B_ID = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000003");
    public static final String USER_B_EMAIL = "users-b@test.local";

    // datasets/no-secrets-in-logs.yml
    public static final UUID LOGS_USER_ID = UUID.fromString("e1e1e1e1-0000-0000-0000-000000000001");
    public static final String LOGS_USER_EMAIL = "logs-user@test.local";
    /** The vault the user holds MANAGE on. */
    public static final UUID LOGS_VAULT_ID = UUID.fromString("e2e2e2e2-0000-0000-0000-000000000001");

    // datasets/secret-trash.yml
    public static final String TRASH_MANAGER_EMAIL = "trash-manager@test.local";
    public static final String TRASH_WRITER_EMAIL = "trash-writer@test.local";
    /** The manager holds MANAGE on it, the writer WRITE. */
    public static final UUID TRASH_VAULT_ID = UUID.fromString("72727272-0000-0000-0000-000000000001");

    // datasets/secret-versions.yml
    public static final String VERSIONS_EDITOR_EMAIL = "versions-editor@test.local";
    public static final String VERSIONS_READER_EMAIL = "versions-reader@test.local";
    /** The editor holds MANAGE on it, the reader READ. */
    public static final UUID VERSIONS_VAULT_ID = UUID.fromString("75757575-0000-0000-0000-000000000001");

    // datasets/vault-overview.yml
    public static final String OVERVIEW_ADMIN_EMAIL = "overview-admin@test.local";
    public static final String OVERVIEW_OWNER_EMAIL = "overview-owner@test.local";
    public static final String OVERVIEW_AUDITOR_EMAIL = "overview-auditor@test.local";
    /** Owner MANAGE, reader READ, and the group (reader, colleague, auditor) READ. */
    public static final UUID OVERVIEW_PROJECT_VAULT_ID = UUID.fromString("78787878-0000-0000-0000-000000000001");

    // datasets/access-grants.yml
    public static final UUID ACCESS_WRITER_ID = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    public static final String ACCESS_WRITER_EMAIL = "access-writer@test.local";
    public static final UUID ACCESS_OUTSIDER_ID = UUID.fromString("cccccccc-0000-0000-0000-000000000002");
    public static final String ACCESS_OUTSIDER_EMAIL = "access-outsider@test.local";
    public static final UUID ACCESS_AUDITOR_ID = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    public static final String ACCESS_AUDITOR_EMAIL = "access-auditor@test.local";
    public static final UUID ACCESS_ADMIN_ID = UUID.fromString("cccccccc-0000-0000-0000-000000000004");
    public static final String ACCESS_ADMIN_EMAIL = "access-admin@test.local";
    /** The vault the writer holds WRITE (and the auditor READ) on. */
    public static final UUID ACCESS_VAULT_ID = UUID.fromString("eeeeeeee-0000-0000-0000-000000000001");


    // datasets/vaults.yml
    public static final UUID VAULTS_ADMIN_ID = UUID.fromString("f1f1f1f1-0000-0000-0000-000000000001");
    public static final String VAULTS_ADMIN_EMAIL = "vaults-admin@test.local";
    public static final UUID VAULTS_MEMBER_ID = UUID.fromString("f1f1f1f1-0000-0000-0000-000000000002");
    public static final String VAULTS_MEMBER_EMAIL = "vaults-member@test.local";
    public static final String VAULTS_OUTSIDER_EMAIL = "vaults-outsider@test.local";
    /** The vault the member holds WRITE on. */
    public static final UUID VAULTS_SHARED_ID = UUID.fromString("f2f2f2f2-0000-0000-0000-000000000001");


    // datasets/vault-members.yml
    public static final String MEMBERS_ADMIN_EMAIL = "members-admin@test.local";
    public static final UUID MEMBERS_MANAGER_ID = UUID.fromString("f4f4f4f4-0000-0000-0000-000000000002");
    public static final String MEMBERS_MANAGER_EMAIL = "members-manager@test.local";
    public static final UUID MEMBERS_COLLEAGUE_ID = UUID.fromString("f4f4f4f4-0000-0000-0000-000000000003");
    public static final String MEMBERS_COLLEAGUE_EMAIL = "members-colleague@test.local";
    public static final String MEMBERS_AUDITOR_EMAIL = "members-auditor@test.local";
    public static final String MEMBERS_PO_EMAIL = "members-po@test.local";
    /** The project vault the manager holds MANAGE on. */
    public static final UUID MEMBERS_VAULT_ID = UUID.fromString("f5f5f5f5-0000-0000-0000-000000000001");


    // datasets/groups.yml
    public static final UUID GROUPS_ADMIN_ID = UUID.fromString("d1d1d1d1-0000-0000-0000-000000000001");
    public static final String GROUPS_ADMIN_EMAIL = "groups-admin@test.local";
    public static final UUID GROUPS_MEMBER_ID = UUID.fromString("d1d1d1d1-0000-0000-0000-000000000002");
    public static final String GROUPS_MEMBER_EMAIL = "groups-member@test.local";
    public static final UUID GROUPS_COLLEAGUE_ID = UUID.fromString("d1d1d1d1-0000-0000-0000-000000000003");
    public static final String GROUPS_COLLEAGUE_EMAIL = "groups-colleague@test.local";
    /** The seeded group; the member is in it, the colleague is not. */
    public static final UUID GROUPS_TEAM_ID = UUID.fromString("d2d2d2d2-0000-0000-0000-000000000001");


    // datasets/secrets.yml
    public static final String SECRETS_WRITER_EMAIL = "secrets-writer@test.local";
    public static final String SECRETS_READER_EMAIL = "secrets-reader@test.local";
    public static final String SECRETS_MANAGER_EMAIL = "secrets-manager@test.local";
    public static final String SECRETS_OUTSIDER_EMAIL = "secrets-outsider@test.local";
    public static final String SECRETS_AUDITOR_EMAIL = "secrets-auditor@test.local";
    /** Writer WRITE, reader READ, manager MANAGE, auditor READ (still blocked by role). */
    public static final UUID SECRETS_VAULT_ID = UUID.fromString("a2a2a2a2-0000-0000-0000-000000000001");
    /** Archived — read-only; the writer holds WRITE on it. */
    public static final UUID SECRETS_ARCHIVED_VAULT_ID = UUID.fromString("a2a2a2a2-0000-0000-0000-000000000002");

    private TestUsers() {}
}