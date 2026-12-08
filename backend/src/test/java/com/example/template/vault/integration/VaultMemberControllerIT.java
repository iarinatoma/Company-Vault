package com.example.template.vault.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.VaultApiClient;
import com.github.database.rider.core.api.dataset.DataSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import com.example.template.integration.support.GroupApiClient;
import com.example.template.integration.support.SecretApiClient;

/**
 * No {@code @Nested} groups here on purpose: database-rider resolves {@code @DataSet} via
 * {@code Class#getAnnotation}, which never sees the annotation of an enclosing class.
 */
@DataSet("datasets/vault-members.yml")
@DisplayName("Vault members API")
class VaultMemberControllerIT extends AbstractIntegrationTest {

    private static final String VAULT = TestUsers.MEMBERS_VAULT_ID.toString();

    private AuthApiClient authApi;
    private VaultApiClient vaultApi;
    private GroupApiClient groupApi;
    private SecretApiClient secretApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        vaultApi = new VaultApiClient(restTemplate);
        groupApi = new GroupApiClient(restTemplate);
        secretApi = new SecretApiClient(restTemplate);
    }

    private String tokenFor(String email) {
        return authApi.accessTokenFor(email, TestUsers.PASSWORD);
    }

    @Test
    @DisplayName("a project owner creates a project vault and manages it")
    void createProject_asProjectOwner_returns201WithManage() {
        var response = vaultApi.createProject(tokenFor(TestUsers.MEMBERS_PO_EMAIL), "Mobile App", null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(bodyOf(response).get("type").asString()).isEqualTo("PROJECT");
        assertThat(bodyOf(response).get("accessLevel").asString()).isEqualTo("MANAGE");
    }

    @Test
    @DisplayName("a member cannot create a project vault")
    void createProject_asMember_returns403() {
        var response = vaultApi.createProject(tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), "Mine", null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("a manager adds a colleague, who then sees the vault with that level")
    void addMember_colleagueSeesVault() {
        var added = vaultApi.addMember(
                tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");
        assertThat(added.getStatusCode()).isEqualTo(HttpStatus.OK);

        var asColleague = vaultApi.get(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT);
        assertThat(asColleague.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(asColleague).get("accessLevel").asString()).isEqualTo("READ");
    }

    @Test
    @DisplayName("a member with only READ cannot see or change the member list")
    void members_asReader_returns403() {
        vaultApi.addMember(tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");

        var response = vaultApi.members(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("a removed member loses access immediately")
    void removeMember_revokesAccessImmediately() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        vaultApi.addMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "WRITE");

        var removed = vaultApi.removeMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_ID.toString());

        assertThat(removed.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        var asColleague = vaultApi.get(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT);
        assertThat(asColleague.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("the last manager cannot remove themselves (409 LAST_MANAGER)")
    void removeLastManager_returns409() {
        var response = vaultApi.removeMember(
                tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, TestUsers.MEMBERS_MANAGER_ID.toString());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(bodyOf(response).get("code").asString()).isEqualTo("LAST_MANAGER");
    }

    @Test
    @DisplayName("an auditor cannot be added to a vault")
    void addAuditor_returns400() {
        var response = vaultApi.addMember(
                tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, TestUsers.MEMBERS_AUDITOR_EMAIL, "READ");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("an administrator sees who has access without being a member (access recovery)")
    void members_asAdmin_returnsMembers() {
        var response = vaultApi.members(tokenFor(TestUsers.MEMBERS_ADMIN_EMAIL), VAULT);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(response).get(0).get("email").asString()).isEqualTo(TestUsers.MEMBERS_MANAGER_EMAIL);
        assertThat(bodyOf(response).get(0).get("accessLevel").asString()).isEqualTo("MANAGE");
    }


    @Test
    @DisplayName("a group given access lets its members see the vault; removing the group takes it away")
    void groupAccess_membersOfGroupSeeVault() {
        String admin = tokenFor(TestUsers.MEMBERS_ADMIN_EMAIL);
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        String groupId = bodyOf(groupApi.create(admin, "Backend Team", null)).get("id").asString();
        groupApi.addMember(admin, groupId, TestUsers.MEMBERS_COLLEAGUE_ID.toString());

        var added = vaultApi.setGroupLevel(manager, VAULT, groupId, "READ");

        assertThat(added.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(added).get("name").asString()).isEqualTo("Backend Team");
        assertThat(bodyOf(vaultApi.get(colleague, VAULT)).get("accessLevel").asString()).isEqualTo("READ");
        assertThat(bodyOf(vaultApi.groups(manager, VAULT)).size()).isEqualTo(1);

        assertThat(vaultApi.removeGroup(manager, VAULT, groupId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(vaultApi.get(colleague, VAULT).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("a colleague without MANAGE cannot give a group access")
    void setGroupLevel_withoutManage_returns403() {
        String admin = tokenFor(TestUsers.MEMBERS_ADMIN_EMAIL);
        String groupId = bodyOf(groupApi.create(admin, "Ops", null)).get("id").asString();

        var response = vaultApi.setGroupLevel(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT, groupId, "READ");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }


    private String newFolder(String name) {
        return bodyOf(vaultApi.createFolder(tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, name))
                .get("id")
                .asString();
    }

    @Test
    @DisplayName("the vault manager inherits MANAGE on a folder and gives a colleague access to it")
    void folderAccess_vaultManagerGrantsColleague() {
        String folderId = newFolder("Produktion");
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);

        var added = vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");

        assertThat(added.getStatusCode()).isEqualTo(HttpStatus.OK);
        var members = bodyOf(vaultApi.folderMembers(manager, VAULT, folderId));
        assertThat(members.size()).isEqualTo(1);
        assertThat(members.get(0).get("accessLevel").asString()).isEqualTo("READ");
    }

    @Test
    @DisplayName("MANAGE on the folder alone is enough to manage it — but not the vault")
    void folderAccess_folderManagerManagesOnlyTheFolder() {
        String folderId = newFolder("Dev");
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "MANAGE");

        assertThat(vaultApi.folderMembers(colleague, VAULT, folderId).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(vaultApi.members(colleague, VAULT).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("WRITE on the vault is not enough to manage a folder's access")
    void folderAccess_withOnlyWrite_returns403() {
        String folderId = newFolder("Ops");
        vaultApi.addMember(
                tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "WRITE");

        var response = vaultApi.folderMembers(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT, folderId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("an auditor cannot be given access to a folder")
    void folderAccess_auditor_returns400() {
        String folderId = newFolder("Audit");

        var response = vaultApi.addFolderMember(
                tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, folderId, TestUsers.MEMBERS_AUDITOR_EMAIL, "READ");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }    

    
    @Test
    @DisplayName("removing someone from the vault also removes their own access on its folders")
    void removeFromVault_alsoRemovesFolderAccess() {
        String folderId = newFolder("Intern");
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        vaultApi.addMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "WRITE");

        vaultApi.removeMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_ID.toString());

        assertThat(bodyOf(vaultApi.folderMembers(manager, VAULT, folderId)).size()).isEqualTo(0);
    
    }


    @Test
    @DisplayName("NO_ACCESS on a folder hides the folder and its secrets from someone who can read the vault")
    void folderNoAccess_hidesFolderAndItsSecrets() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String folderId = newFolder("Produktion");
        String hiddenId = bodyOf(secretApi.createIn(manager, VAULT, folderId, "Prod DB", "p4ss")).get("id").asString();
        secretApi.create(manager, VAULT, "Wi-Fi", "guest");
        vaultApi.addMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "NO_ACCESS");
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);

        var secrets = bodyOf(secretApi.list(colleague, VAULT));
        assertThat(secrets.size()).isEqualTo(1);
        assertThat(secrets.get(0).get("name").asString()).isEqualTo("Wi-Fi");
        assertThat(bodyOf(vaultApi.folders(colleague, VAULT)).size()).isEqualTo(0);
        assertThat(secretApi.reveal(colleague, VAULT, hiddenId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("READ on a folder overrides WRITE on the vault: the secret is visible but cannot be edited")
    void folderReadOverride_blocksEditingInsideOnly() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String folderId = newFolder("Billing");
        String insideId = bodyOf(secretApi.createIn(manager, VAULT, folderId, "Stripe", "sk")).get("id").asString();
        String outsideId = bodyOf(secretApi.create(manager, VAULT, "Printer", "1234")).get("id").asString();
        vaultApi.addMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "WRITE");
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);

        assertThat(secretApi.reveal(colleague, VAULT, insideId).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secretApi.update(colleague, VAULT, insideId, "Stripe", "new").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(secretApi.update(colleague, VAULT, outsideId, "Printer", "5678").getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("access to one folder only lets a contractor into the vault, where they see just that folder")
    void folderOnlyAccess_seesOnlyThatFolder() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String folderId = newFolder("Contractor");
        secretApi.createIn(manager, VAULT, folderId, "Staging key", "abc");
        secretApi.create(manager, VAULT, "Root secret", "xyz");
        newFolder("Internal");
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);

        var secrets = bodyOf(secretApi.list(colleague, VAULT));
        assertThat(secrets.size()).isEqualTo(1);
        assertThat(secrets.get(0).get("name").asString()).isEqualTo("Staging key");
        var folders = bodyOf(vaultApi.folders(colleague, VAULT));
        assertThat(folders.size()).isEqualTo(1);
        assertThat(folders.get(0).get("name").asString()).isEqualTo("Contractor");
    }  

    
    @Test
    @DisplayName("who has access to a secret: effective level and source per person; a reader may not look, an admin may")
    void secretAccess_listsEffectiveLevelsAndSources() {
        String admin = tokenFor(TestUsers.MEMBERS_ADMIN_EMAIL);
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String folderId = newFolder("Support");
        String secretId = bodyOf(secretApi.createIn(manager, VAULT, folderId, "Jira token", "t0k")).get("id").asString();
        String groupId = bodyOf(groupApi.create(admin, "Helpdesk", null)).get("id").asString();
        groupApi.addMember(admin, groupId, TestUsers.MEMBERS_COLLEAGUE_ID.toString());
        vaultApi.setGroupLevel(manager, VAULT, groupId, "READ");
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_PO_EMAIL, "WRITE");

        var response = secretApi.access(manager, VAULT, secretId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        var body = bodyOf(response);
        var rows = new java.util.HashMap<String, tools.jackson.databind.JsonNode>();
        for (int i = 0; i < body.size(); i++) {
            rows.put(body.get(i).get("email").asString(), body.get(i));
        }
        assertThat(rows).hasSize(3);
        assertThat(rows.get(TestUsers.MEMBERS_MANAGER_EMAIL).get("accessLevel").asString()).isEqualTo("MANAGE");
        assertThat(rows.get(TestUsers.MEMBERS_MANAGER_EMAIL).get("grantedOn").asString()).isEqualTo("VAULT");
        assertThat(rows.get(TestUsers.MEMBERS_COLLEAGUE_EMAIL).get("accessLevel").asString()).isEqualTo("READ");
        assertThat(rows.get(TestUsers.MEMBERS_COLLEAGUE_EMAIL).get("viaGroup").asString()).isEqualTo("Helpdesk");
        assertThat(rows.get(TestUsers.MEMBERS_PO_EMAIL).get("accessLevel").asString()).isEqualTo("WRITE");
        assertThat(rows.get(TestUsers.MEMBERS_PO_EMAIL).get("grantedOn").asString()).isEqualTo("FOLDER");

        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        assertThat(secretApi.access(colleague, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(secretApi.access(admin, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.OK);
    }  
}