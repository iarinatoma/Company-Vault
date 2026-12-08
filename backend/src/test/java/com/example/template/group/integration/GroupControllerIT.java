package com.example.template.group.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.GroupApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.UserApiClient;
import com.github.database.rider.core.api.dataset.DataSet;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * No {@code @Nested} groups here on purpose: database-rider resolves {@code @DataSet} via
 * {@code Class#getAnnotation}, which never sees the annotation of an enclosing class.
 */
@DataSet("datasets/groups.yml")
@DisplayName("Group API")
class GroupControllerIT extends AbstractIntegrationTest {

    private static final String TEAM = TestUsers.GROUPS_TEAM_ID.toString();

    private AuthApiClient authApi;
    private GroupApiClient groupApi;
    private UserApiClient userApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        groupApi = new GroupApiClient(restTemplate);
        userApi = new UserApiClient(restTemplate);
    }

    private String adminToken() {
        return authApi.accessTokenFor(TestUsers.GROUPS_ADMIN_EMAIL, TestUsers.PASSWORD);
    }

    private static String uniqueName(String prefix) {
        return prefix + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    @DisplayName("a member can neither list nor create groups — group management is for admins")
    void member_isForbidden() {
        String token = authApi.accessTokenFor(TestUsers.GROUPS_MEMBER_EMAIL, TestUsers.PASSWORD);

        assertThat(groupApi.list(token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(groupApi.create(token, uniqueName("Members"), null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(groupApi.addMember(token, TEAM, TestUsers.GROUPS_COLLEAGUE_ID.toString()).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("answers 401 without a token")
    void anonymous_returns401() {
        assertThat(groupApi.list(null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("the admin lists the seeded group with its member count")
    void list_showsSeededGroup() {
        var response = groupApi.get(adminToken(), TEAM);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(response).get("name").asString()).isEqualTo("Groups Fixture Team");
        assertThat(bodyOf(response).get("memberCount").asLong()).isEqualTo(1L);
    }

    @Test
    @DisplayName("the admin creates and renames a group; a duplicate name (any case) is rejected")
    void createRenameAndDuplicate() {
        String token = adminToken();
        String name = uniqueName("Backend");

        var created = groupApi.create(token, name, "Java and Spring");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String groupId = bodyOf(created).get("id").asString();

        var duplicate = groupApi.create(token, name.toUpperCase(), null);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(bodyOf(duplicate).get("code").asString()).isEqualTo("GROUP_NAME_ALREADY_EXISTS");

        String newName = uniqueName("Backend Team");
        var renamed = groupApi.update(token, groupId, newName, null);
        assertThat(renamed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(renamed).get("name").asString()).isEqualTo(newName);
        assertThat(bodyOf(renamed).hasNonNull("description")).isFalse();
    }

    @Test
    @DisplayName("the admin adds and removes members; adding twice is rejected")
    void addListAndRemoveMembers() {
        String token = adminToken();
        String colleague = TestUsers.GROUPS_COLLEAGUE_ID.toString();

        assertThat(groupApi.addMember(token, TEAM, colleague).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var twice = groupApi.addMember(token, TEAM, colleague);
        assertThat(twice.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(bodyOf(twice).get("code").asString()).isEqualTo("GROUP_MEMBER_ALREADY_EXISTS");

        var members = groupApi.members(token, TEAM);
        assertThat(members.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(members).size()).isEqualTo(2);
        assertThat(bodyOf(members).get(0).get("email").asString()).isEqualTo(TestUsers.GROUPS_COLLEAGUE_EMAIL);

        assertThat(groupApi.removeMember(token, TEAM, colleague).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(bodyOf(groupApi.members(token, TEAM)).size()).isEqualTo(1);
    }

    @Test
    @DisplayName("adding an unknown user answers 404")
    void addMember_unknownUser_returns404() {
        var response = groupApi.addMember(adminToken(), TEAM, UUID.randomUUID().toString());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(bodyOf(response).get("code").asString()).isEqualTo("USER_NOT_FOUND");
    }

    @Test
    @DisplayName("deleting a group removes it; the member's account stays")
    void delete_removesGroup() {
        String token = adminToken();

        assertThat(groupApi.delete(token, TEAM).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        var gone = groupApi.get(token, TEAM);
        assertThat(gone.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(bodyOf(gone).get("code").asString()).isEqualTo("GROUP_NOT_FOUND");
        assertThat(userApi.getById(token, TestUsers.GROUPS_MEMBER_ID.toString()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("deleting a user who is in a group also removes the membership")
    void deleteUser_inGroup_removesMembership() {
        String token = adminToken();

        assertThat(userApi.delete(token, TestUsers.GROUPS_MEMBER_ID.toString()).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(bodyOf(groupApi.members(token, TEAM)).size()).isZero();
        assertThat(bodyOf(groupApi.get(token, TEAM)).get("memberCount").asLong()).isZero();
    }
}