package com.example.template.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.group.dto.AddGroupMemberRequest;
import com.example.template.group.dto.CreateGroupRequest;
import com.example.template.group.dto.GroupMemberResponse;
import com.example.template.group.dto.UpdateGroupRequest;
import com.example.template.group.event.GroupDeletedEvent;
import com.example.template.group.model.UserGroup;
import com.example.template.group.model.UserGroupMember;
import com.example.template.group.repository.UserGroupMemberRepository;
import com.example.template.group.repository.UserGroupRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.Role;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("GroupService")
class GroupServiceTest {

    private static final AuthPrincipal ADMIN =
            new AuthPrincipal(UUID.randomUUID(), "admin@example.com", Role.ADMINISTRATOR);

    @Mock
    private UserGroupRepository groupRepository;

    @Mock
    private UserGroupMemberRepository memberRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private GroupService service;

    private static void stored(Object entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(entity, "createdAt", Instant.now());
        ReflectionTestUtils.setField(entity, "updatedAt", Instant.now());
    }

    private static UserGroup storedGroup(String name) {
        var group = new UserGroup();
        group.setName(name);
        stored(group);
        return group;
    }

    private static User storedUser(String email) {
        var user = new User();
        user.setEmail(email);
        user.setRole(Role.MEMBER);
        stored(user);
        return user;
    }

    private static UserGroupMember storedMembership(UUID groupId, UUID userId) {
        var membership = new UserGroupMember();
        membership.setGroupId(groupId);
        membership.setUserId(userId);
        stored(membership);
        return membership;
    }

    private static ErrorCode codeOf(Throwable exception) {
        return ((ApiException) exception).errorCode();
    }

    private void savesAsIs() {
        when(groupRepository.save(any(UserGroup.class))).thenAnswer(invocation -> {
            UserGroup saved = invocation.getArgument(0);
            stored(saved);
            return saved;
        });
    }

    @Test
    @DisplayName("creating trims the name, drops a blank description and remembers the creator")
    void create_trimsNameAndStoresCreator() {
        when(groupRepository.existsByNameIgnoreCase("Backend Team")).thenReturn(false);
        savesAsIs();

        var created = service.create(ADMIN, new CreateGroupRequest("  Backend Team ", "   "));

        var saved = ArgumentCaptor.forClass(UserGroup.class);
        verify(groupRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Backend Team");
        assertThat(saved.getValue().getDescription()).isNull();
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(ADMIN.userId());
        assertThat(created.name()).isEqualTo("Backend Team");
        assertThat(created.memberCount()).isZero();
    }

    @Test
    @DisplayName("a second group with the same name (any case) is rejected")
    void create_duplicateName_isRejected() {
        when(groupRepository.existsByNameIgnoreCase("devops")).thenReturn(true);

        assertThatThrownBy(() -> service.create(ADMIN, new CreateGroupRequest("devops", null)))
                .extracting(GroupServiceTest::codeOf)
                .isEqualTo(ErrorCode.GROUP_NAME_ALREADY_EXISTS);
        verify(groupRepository, never()).save(any());
    }

    @Test
    @DisplayName("renaming changes name and description and keeps the member count")
    void update_renamesGroup() {
        var group = storedGroup("Backend");
        UUID groupId = group.requireId();
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(groupRepository.existsByNameIgnoreCaseAndIdNot("Backend Team", groupId)).thenReturn(false);
        when(groupRepository.saveAndFlush(group)).thenReturn(group);
        when(memberRepository.countByGroupId(groupId)).thenReturn(3L);

        var updated = service.update(ADMIN, groupId, new UpdateGroupRequest("Backend Team", " Java and Spring "));

        assertThat(updated.name()).isEqualTo("Backend Team");
        assertThat(updated.description()).isEqualTo("Java and Spring");
        assertThat(updated.memberCount()).isEqualTo(3L);
    }

    @Test
    @DisplayName("renaming to the name of another group is rejected")
    void update_toNameOfAnotherGroup_isRejected() {
        var group = storedGroup("Backend");
        UUID groupId = group.requireId();
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(groupRepository.existsByNameIgnoreCaseAndIdNot("DevOps", groupId)).thenReturn(true);

        assertThatThrownBy(() -> service.update(ADMIN, groupId, new UpdateGroupRequest("DevOps", null)))
                .extracting(GroupServiceTest::codeOf)
                .isEqualTo(ErrorCode.GROUP_NAME_ALREADY_EXISTS);
        verify(groupRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("an unknown group is not found")
    void get_unknownGroup_isNotFound() {
        UUID groupId = UUID.randomUUID();
        when(groupRepository.findById(groupId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(groupId))
                .extracting(GroupServiceTest::codeOf)
                .isEqualTo(ErrorCode.GROUP_NOT_FOUND);
    }

    @Test
    @DisplayName("deleting announces the deletion first, then removes the memberships and the group")
    void delete_publishesEventAndRemovesMemberships() {
        var group = storedGroup("Contractors");
        UUID groupId = group.requireId();
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));

        service.delete(ADMIN, groupId);

        var order = inOrder(events, memberRepository, groupRepository);
        order.verify(events).publishEvent(new GroupDeletedEvent(groupId));
        order.verify(memberRepository).deleteAllByGroupId(groupId);
        order.verify(groupRepository).delete(group);
    }

    @Test
    @DisplayName("adding a user creates the membership")
    void addMember_addsUser() {
        var group = storedGroup("DevOps");
        UUID groupId = group.requireId();
        var user = storedUser("alice@example.com");
        UUID userId = user.requireId();
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(memberRepository.existsByGroupIdAndUserId(groupId, userId)).thenReturn(false);
        when(memberRepository.save(any(UserGroupMember.class))).thenAnswer(invocation -> {
            UserGroupMember saved = invocation.getArgument(0);
            stored(saved);
            return saved;
        });

        var added = service.addMember(ADMIN, groupId, new AddGroupMemberRequest(userId));

        assertThat(added.userId()).isEqualTo(userId);
        assertThat(added.email()).isEqualTo("alice@example.com");
    }

    @Test
    @DisplayName("adding an unknown user is rejected")
    void addMember_unknownUser_isNotFound() {
        var group = storedGroup("DevOps");
        UUID groupId = group.requireId();
        UUID userId = UUID.randomUUID();
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addMember(ADMIN, groupId, new AddGroupMemberRequest(userId)))
                .extracting(GroupServiceTest::codeOf)
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("adding the same user twice is rejected")
    void addMember_twice_isRejected() {
        var group = storedGroup("DevOps");
        UUID groupId = group.requireId();
        var user = storedUser("alice@example.com");
        UUID userId = user.requireId();
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(memberRepository.existsByGroupIdAndUserId(groupId, userId)).thenReturn(true);

        assertThatThrownBy(() -> service.addMember(ADMIN, groupId, new AddGroupMemberRequest(userId)))
                .extracting(GroupServiceTest::codeOf)
                .isEqualTo(ErrorCode.GROUP_MEMBER_ALREADY_EXISTS);
        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("removing a member deletes the membership; removing a non-member changes nothing")
    void removeMember_removesOnlyExistingMembership() {
        var group = storedGroup("DevOps");
        UUID groupId = group.requireId();
        UUID memberId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        var membership = storedMembership(groupId, memberId);
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(memberRepository.findByGroupIdAndUserId(groupId, memberId)).thenReturn(Optional.of(membership));
        when(memberRepository.findByGroupIdAndUserId(groupId, strangerId)).thenReturn(Optional.empty());

        service.removeMember(ADMIN, groupId, memberId);
        service.removeMember(ADMIN, groupId, strangerId);

        verify(memberRepository).delete(membership);
        verify(memberRepository, times(1)).delete(any(UserGroupMember.class));
    }

    @Test
    @DisplayName("members are listed with their email, sorted by email")
    void members_sortedByEmail() {
        var group = storedGroup("DevOps");
        UUID groupId = group.requireId();
        var zoe = storedUser("zoe@example.com");
        var bob = storedUser("bob@example.com");
        when(groupRepository.findById(groupId)).thenReturn(Optional.of(group));
        when(memberRepository.findAllByGroupId(groupId))
                .thenReturn(List.of(storedMembership(groupId, zoe.requireId()), storedMembership(groupId, bob.requireId())));
        when(userRepository.findAllById(any())).thenReturn(List.of(zoe, bob));

        var members = service.members(groupId);

        assertThat(members).extracting(GroupMemberResponse::email).containsExactly("bob@example.com", "zoe@example.com");
    }
}