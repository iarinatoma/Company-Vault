package com.example.template.access.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AccessRequestApiClient;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.VaultApiClient;
import com.github.database.rider.core.api.dataset.DataSet;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Access requests (spec 4.4, optional), end to end. One can only ask inside a vault one is already
 * in — for more on the vault or for a folder — and whoever manages it decides.
 */
@DataSet("datasets/access-requests.yml")
@DisplayName("Access requests API")
class AccessRequestIT extends AbstractIntegrationTest {

    private static final String ADMIN = "requests-admin@test.local";
    private static final String MANAGER = "requests-manager@test.local";
    private static final String REQUESTER = "requests-requester@test.local";
    private static final String AUDITOR = "requests-auditor@test.local";
    private static final String BILLING = "b8b8b8b8-0000-0000-0000-000000000001";
    private static final String PRIVATE = "b8b8b8b8-0000-0000-0000-000000000002";
    private static final String OLD_WIKI = "b8b8b8b8-0000-0000-0000-000000000003";

    private AuthApiClient authApi;
    private VaultApiClient vaultApi;
    private AccessRequestApiClient requestApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        vaultApi = new VaultApiClient(restTemplate);
        requestApi = new AccessRequestApiClient(restTemplate);
    }

    private String tokenFor(String email) {
        return authApi.accessTokenFor(email, TestUsers.PASSWORD);
    }

    /** The requester becomes a reader of Billing — from then on they may ask for more there. */
    private void requesterReadsBilling() {
        vaultApi.addMember(tokenFor(MANAGER), BILLING, REQUESTER, "READ");
    }

    private String askForWriteOnBilling(String token) {
        var created = requestApi.create(token, "VAULT", BILLING, "WRITE", "I keep the invoices up to date", null);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return bodyOf(created).get("id").asString();
    }

    @Test
    @DisplayName("a reader asks for WRITE, the manager approves, and they can edit")
    void askAndApprove_givesTheRequestedAccess() {
        requesterReadsBilling();
        String requester = tokenFor(REQUESTER);
        String manager = tokenFor(MANAGER);

        String requestId = askForWriteOnBilling(requester);

        var inbox = bodyOf(requestApi.pending(manager, BILLING));
        assertThat(inbox.size()).isEqualTo(1);
        assertThat(inbox.get(0).get("requesterEmail").asString()).isEqualTo(REQUESTER);
        assertThat(inbox.get(0).get("reason").asString()).isEqualTo("I keep the invoices up to date");

        var approved = requestApi.approve(manager, requestId);

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(approved).get("status").asString()).isEqualTo("APPROVED");
        assertThat(bodyOf(vaultApi.get(requester, BILLING)).get("accessLevel").asString()).isEqualTo("WRITE");
        assertThat(bodyOf(requestApi.mine(requester)).get(0).get("status").asString()).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("someone who is not in the vault cannot ask for it (403) — they do not even learn it exists")
    void outsider_cannotAsk() {
        var response = requestApi.create(tokenFor(REQUESTER), "VAULT", BILLING, "READ", null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("a denied request changes nothing")
    void deny_changesNothing() {
        requesterReadsBilling();
        String requester = tokenFor(REQUESTER);
        String requestId = askForWriteOnBilling(requester);

        var denied = requestApi.deny(tokenFor(MANAGER), requestId);

        assertThat(bodyOf(denied).get("status").asString()).isEqualTo("DENIED");
        assertThat(bodyOf(vaultApi.get(requester, BILLING)).get("accessLevel").asString()).isEqualTo("READ");
        assertThat(bodyOf(requestApi.mine(requester)).get(0).get("status").asString()).isEqualTo("DENIED");
    }

    @Test
    @DisplayName("a second open request for the same vault is refused (409)")
    void secondOpenRequest_returns409() {
        requesterReadsBilling();
        String requester = tokenFor(REQUESTER);
        askForWriteOnBilling(requester);

        var again = requestApi.create(requester, "VAULT", BILLING, "MANAGE", null, null);

        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(bodyOf(again).get("code").asString()).isEqualTo("ACCESS_REQUEST_ALREADY_PENDING");
    }

    @Test
    @DisplayName("nothing to ask in a personal or an archived vault, and auditors cannot ask")
    void personalArchivedAndAuditor_areRefused() {
        String requester = tokenFor(REQUESTER);

        assertThat(requestApi.create(requester, "VAULT", PRIVATE, "READ", null, null).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(requestApi.create(requester, "VAULT", OLD_WIKI, "WRITE", null, null).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(requestApi.create(tokenFor(AUDITOR), "VAULT", BILLING, "READ", null, null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("only a manager decides; the requester can withdraw, and a closed request cannot be approved")
    void onlyManagersDecide_requesterCanWithdraw() {
        requesterReadsBilling();
        String requester = tokenFor(REQUESTER);
        String requestId = askForWriteOnBilling(requester);

        assertThat(requestApi.approve(requester, requestId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(bodyOf(requestApi.pending(requester, BILLING)).size()).isEqualTo(0);

        var withdrawn = requestApi.withdraw(requester, requestId);

        assertThat(bodyOf(withdrawn).get("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(requestApi.approve(tokenFor(MANAGER), requestId).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("an administrator can decide too (access recovery)")
    void admin_canApprove() {
        requesterReadsBilling();
        String requestId = askForWriteOnBilling(tokenFor(REQUESTER));

        var approved = requestApi.approve(tokenFor(ADMIN), requestId);

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(vaultApi.get(tokenFor(REQUESTER), BILLING)).get("accessLevel").asString())
                .isEqualTo("WRITE");
    }

    @Test
    @DisplayName("a contractor with one folder asks for the whole vault for 7 days and gets it until then")
    void contractor_asksForVaultWithEndDate() {
        String manager = tokenFor(MANAGER);
        String folderId = bodyOf(vaultApi.createFolder(manager, BILLING, "Contractor")).get("id").asString();
        vaultApi.addFolderMember(manager, BILLING, folderId, REQUESTER, "READ");
        String until = Instant.now().plus(Duration.ofDays(7)).toString();
        var created = requestApi.create(tokenFor(REQUESTER), "VAULT", BILLING, "READ", "Audit week", until);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        requestApi.approve(manager, bodyOf(created).get("id").asString());

        var members = bodyOf(vaultApi.members(manager, BILLING));
        JsonNode requesterRow = null;
        for (int i = 0; i < members.size(); i++) {
            if (REQUESTER.equals(members.get(i).get("email").asString())) {
                requesterRow = members.get(i);
            }
        }
        assertThat(requesterRow).isNotNull();
        assertThat(requesterRow.get("accessLevel").asString()).isEqualTo("READ");
        assertThat(requesterRow.get("expiresAt").isNull()).isFalse();
    }

    @Test
    @DisplayName("a reader asks for WRITE for 7 days: approved as a temporary upgrade that falls back to READ")
    void writeForAWhile_isATemporaryUpgrade() {
        requesterReadsBilling();
        String manager = tokenFor(MANAGER);
        String until = Instant.now().plus(Duration.ofDays(7)).toString();
        var created = requestApi.create(tokenFor(REQUESTER), "VAULT", BILLING, "WRITE", "Migration week", until);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        requestApi.approve(manager, bodyOf(created).get("id").asString());

        var members = bodyOf(vaultApi.members(manager, BILLING));
        JsonNode requesterRow = null;
        for (int i = 0; i < members.size(); i++) {
            if (REQUESTER.equals(members.get(i).get("email").asString())) {
                requesterRow = members.get(i);
            }
        }
        assertThat(requesterRow).isNotNull();
        assertThat(requesterRow.get("accessLevel").asString()).isEqualTo("WRITE");
        assertThat(requesterRow.get("expiresAt").isNull()).isFalse();
        assertThat(requesterRow.get("thenLevel").asString()).isEqualTo("READ");
    }

    @Test
    @DisplayName("a reader asks for WRITE on one folder; the folder grant is created on approval")
    void folderRequest_givesAccessOnTheFolder() {
        String manager = tokenFor(MANAGER);
        String folderId = bodyOf(vaultApi.createFolder(manager, BILLING, "Invoices")).get("id").asString();
        requesterReadsBilling();
        var created = requestApi.create(tokenFor(REQUESTER), "FOLDER", folderId, "WRITE", "I send the invoices", null);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var inbox = bodyOf(requestApi.pending(manager, BILLING));
        assertThat(inbox.get(0).get("folderName").asString()).isEqualTo("Invoices");
        requestApi.approve(manager, bodyOf(created).get("id").asString());

        var folderMembers = bodyOf(vaultApi.folderMembers(manager, BILLING, folderId));
        assertThat(folderMembers.size()).isEqualTo(1);
        assertThat(folderMembers.get(0).get("accessLevel").asString()).isEqualTo("WRITE");
    }
}
