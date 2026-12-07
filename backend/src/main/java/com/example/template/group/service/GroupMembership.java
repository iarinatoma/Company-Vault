package com.example.template.group.service;

import com.example.template.group.model.UserGroupMember;
import com.example.template.group.repository.UserGroupMemberRepository;
import com.example.template.group.repository.UserGroupRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only view of group memberships for other features — mainly access control, where a
 * vault, project or folder can be granted to a whole group ("Zugriff für Gruppe", spec 4.4).
 */
@Service
public class GroupMembership {

    private final UserGroupRepository groupRepository;
    private final UserGroupMemberRepository memberRepository;

    public GroupMembership(UserGroupRepository groupRepository, UserGroupMemberRepository memberRepository) {
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
    }

    /** The ids of all groups the user belongs to; empty if none. */
    @Transactional(readOnly = true)
    public Set<UUID> groupIdsOf(UUID userId) {
        return memberRepository.findAllByUserId(userId).stream()
                .map(UserGroupMember::getGroupId)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** The ids of all users in the group; empty if the group has no members or does not exist. */
    @Transactional(readOnly = true)
    public List<UUID> memberIdsOf(UUID groupId) {
        return memberRepository.findAllByGroupId(groupId).stream()
                .map(UserGroupMember::getUserId)
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID groupId) {
        return groupRepository.existsById(groupId);
    }
}