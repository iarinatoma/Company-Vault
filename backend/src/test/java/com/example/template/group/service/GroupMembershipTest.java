package com.example.template.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.example.template.group.model.UserGroupMember;
import com.example.template.group.repository.UserGroupMemberRepository;
import com.example.template.group.repository.UserGroupRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("GroupMembership")
class GroupMembershipTest {

    @Mock
    private UserGroupRepository groupRepository;

    @Mock
    private UserGroupMemberRepository memberRepository;

    @InjectMocks
    private GroupMembership membership;

    private static UserGroupMember member(UUID groupId, UUID userId) {
        var member = new UserGroupMember();
        member.setGroupId(groupId);
        member.setUserId(userId);
        return member;
    }

    @Test
    @DisplayName("knows every group a user belongs to")
    void groupIdsOf_returnsAllGroupsOfTheUser() {
        UUID userId = UUID.randomUUID();
        UUID backend = UUID.randomUUID();
        UUID devOps = UUID.randomUUID();
        when(memberRepository.findAllByUserId(userId)).thenReturn(List.of(member(backend, userId), member(devOps, userId)));

        assertThat(membership.groupIdsOf(userId)).containsExactlyInAnyOrder(backend, devOps);
    }

    @Test
    @DisplayName("a user in no group has no group ids, and a group knows its members")
    void groupIdsOf_noGroups_isEmpty_and_memberIdsOf_listsMembers() {
        UUID groupId = UUID.randomUUID();
        UUID alice = UUID.randomUUID();
        UUID lonely = UUID.randomUUID();
        when(memberRepository.findAllByUserId(lonely)).thenReturn(List.of());
        when(memberRepository.findAllByGroupId(groupId)).thenReturn(List.of(member(groupId, alice)));

        assertThat(membership.groupIdsOf(lonely)).isEmpty();
        assertThat(membership.memberIdsOf(groupId)).containsExactly(alice);
    }
}