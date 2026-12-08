package com.example.template.group.service;

import com.example.template.audit.event.AuditEventPublished;
import com.example.template.audit.model.AuditAction;
import com.example.template.group.dto.AddGroupMemberRequest;
import com.example.template.group.dto.CreateGroupRequest;
import com.example.template.group.dto.GroupMemberResponse;
import com.example.template.group.dto.GroupResponse;
import com.example.template.group.dto.UpdateGroupRequest;
import com.example.template.group.event.GroupDeletedEvent;
import com.example.template.group.model.UserGroup;
import com.example.template.group.model.UserGroupMember;
import com.example.template.group.repository.UserGroupMemberRepository;
import com.example.template.group.repository.UserGroupRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Group management for administrators (spec 4.4/4.7): create, rename, delete groups and add or
 * remove members. Who may call it is decided by the controller (administrators only); granting
 * a vault to a group is part of access control, which reads memberships via {@link GroupMembership}.
 */
@Service
public class GroupService {

    private static final Logger log = LoggerFactory.getLogger(GroupService.class);

    private final UserGroupRepository groupRepository;
    private final UserGroupMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;

    public GroupService(
            UserGroupRepository groupRepository,
            UserGroupMemberRepository memberRepository,
            UserRepository userRepository,
            ApplicationEventPublisher events) {
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<GroupResponse> list() {
        return groupRepository.findAllByOrderByNameAsc().stream()
                .map(group -> toResponse(group, memberRepository.countByGroupId(group.requireId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public GroupResponse get(UUID groupId) {
        var group = find(groupId);
        return toResponse(group, memberRepository.countByGroupId(groupId));
    }

    @Transactional
    public GroupResponse create(AuthPrincipal principal, CreateGroupRequest request) {
        String name = request.name().strip();
        if (groupRepository.existsByNameIgnoreCase(name)) {
            throw new ApiException(ErrorCode.GROUP_NAME_ALREADY_EXISTS);
        }

        var group = new UserGroup();
        group.setName(name);
        group.setDescription(blankToNull(request.description()));
        group.setCreatedBy(principal.userId());
        group = groupRepository.save(group);

        log.info("Group {} created by {}", group.requireId(), principal.userId());
        events.publishEvent(new AuditEventPublished(
                principal.userId(), AuditAction.GROUP_CREATED, null, group.requireId(), null, null, "group created"));
        return toResponse(group, 0L);
    }

    @Transactional
    public GroupResponse update(AuthPrincipal principal, UUID groupId, UpdateGroupRequest request) {
        var group = find(groupId);
        String name = request.name().strip();
        if (groupRepository.existsByNameIgnoreCaseAndIdNot(name, groupId)) {
            throw new ApiException(ErrorCode.GROUP_NAME_ALREADY_EXISTS);
        }

        group.setName(name);
        group.setDescription(blankToNull(request.description()));
        group = groupRepository.saveAndFlush(group);

        log.info("Group {} updated by {}", groupId, principal.userId());
        events.publishEvent(new AuditEventPublished(
                principal.userId(), AuditAction.GROUP_UPDATED, null, groupId, null, null, "group updated"));
        return toResponse(group, memberRepository.countByGroupId(groupId));
    }

    /** Deletes the group and its memberships; the users themselves stay. */
    @Transactional
    public void delete(AuthPrincipal principal, UUID groupId) {
        var group = find(groupId);
        events.publishEvent(new GroupDeletedEvent(groupId));
        memberRepository.deleteAllByGroupId(groupId);
        groupRepository.delete(group);
        log.info("Group {} deleted by {}", groupId, principal.userId());
        events.publishEvent(new AuditEventPublished(
                principal.userId(), AuditAction.GROUP_DELETED, null, groupId, null, null, "group deleted"));
    }

    /** The members of a group, sorted by email. */
    @Transactional(readOnly = true)
    public List<GroupMemberResponse> members(UUID groupId) {
        find(groupId);
        var memberships = memberRepository.findAllByGroupId(groupId);
        var users = userRepository
                .findAllById(memberships.stream().map(UserGroupMember::getUserId).toList())
                .stream()
                .collect(Collectors.toMap(User::requireId, Function.identity()));
        return memberships.stream()
                .filter(membership -> users.containsKey(membership.getUserId()))
                .map(membership -> toMemberResponse(membership, users.get(membership.getUserId())))
                .sorted(Comparator.comparing(GroupMemberResponse::email))
                .toList();
    }

    @Transactional
    public GroupMemberResponse addMember(AuthPrincipal principal, UUID groupId, AddGroupMemberRequest request) {
        find(groupId);
        UUID userId = request.userId();
        var user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (memberRepository.existsByGroupIdAndUserId(groupId, userId)) {
            throw new ApiException(ErrorCode.GROUP_MEMBER_ALREADY_EXISTS);
        }

        var membership = new UserGroupMember();
        membership.setGroupId(groupId);
        membership.setUserId(userId);
        membership = memberRepository.save(membership);

        log.info("User {} added to group {} by {}", userId, groupId, principal.userId());
        events.publishEvent(new AuditEventPublished(
                principal.userId(), AuditAction.PERMISSION_CHANGED, null, groupId, null, null,
                "user " + userId + " added to group"));
        return toMemberResponse(membership, user);
    }

    /** Removes a user from a group; removing someone who is not a member changes nothing. */
    @Transactional
    public void removeMember(AuthPrincipal principal, UUID groupId, UUID userId) {
        find(groupId);
        memberRepository.findByGroupIdAndUserId(groupId, userId).ifPresent(membership -> {
            memberRepository.delete(membership);
            log.info("User {} removed from group {} by {}", userId, groupId, principal.userId());
            events.publishEvent(new AuditEventPublished(
                    principal.userId(), AuditAction.PERMISSION_CHANGED, null, groupId, null, null,
                    "user " + userId + " removed from group"));
        });
    }

    private UserGroup find(UUID groupId) {
        return groupRepository.findById(groupId).orElseThrow(() -> new ApiException(ErrorCode.GROUP_NOT_FOUND));
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static GroupResponse toResponse(UserGroup group, long memberCount) {
        return new GroupResponse(
                group.requireId(),
                group.getName(),
                group.getDescription(),
                memberCount,
                Objects.requireNonNull(group.getCreatedAt()),
                Objects.requireNonNull(group.getUpdatedAt()));
    }

    private static GroupMemberResponse toMemberResponse(UserGroupMember membership, User user) {
        return new GroupMemberResponse(
                membership.getUserId(), user.getEmail(), Objects.requireNonNull(membership.getCreatedAt()));
    }
}