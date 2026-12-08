package com.example.template.group.api;

import com.example.template.group.dto.AddGroupMemberRequest;
import com.example.template.group.dto.CreateGroupRequest;
import com.example.template.group.dto.GroupMemberResponse;
import com.example.template.group.dto.GroupResponse;
import com.example.template.group.dto.UpdateGroupRequest;
import com.example.template.group.service.GroupService;
import com.example.template.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Group management (spec 4.4/4.7) — administrators only. */
@RestController
@RequestMapping("/api/v{version}/groups")
@PreAuthorize("hasRole('ADMINISTRATOR')")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @Operation(summary = "List all groups", description = "Administrators only. Sorted by name, with member counts.")
    @GetMapping(version = "1")
    public List<GroupResponse> list() {
        return groupService.list();
    }

    @Operation(summary = "Get one group", description = "Administrators only.")
    @GetMapping(path = "/{groupId}", version = "1")
    public GroupResponse get(@PathVariable UUID groupId) {
        return groupService.get(groupId);
    }

    @Operation(summary = "Create a group", description = "Administrators only. Names are unique regardless of case.")
    @PostMapping(version = "1")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupResponse create(
            @AuthenticationPrincipal AuthPrincipal principal, @Valid @RequestBody CreateGroupRequest request) {
        return groupService.create(principal, request);
    }

    @Operation(summary = "Rename a group or change its description", description = "Administrators only.")
    @PutMapping(path = "/{groupId}", version = "1")
    public GroupResponse update(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID groupId,
            @Valid @RequestBody UpdateGroupRequest request) {
        return groupService.update(principal, groupId, request);
    }

    @Operation(summary = "Delete a group", description = "Administrators only. The members' accounts stay.")
    @DeleteMapping(path = "/{groupId}", version = "1")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID groupId) {
        groupService.delete(principal, groupId);
    }

    @Operation(summary = "List the members of a group", description = "Administrators only. Sorted by email.")
    @GetMapping(path = "/{groupId}/members", version = "1")
    public List<GroupMemberResponse> members(@PathVariable UUID groupId) {
        return groupService.members(groupId);
    }

    @Operation(summary = "Add a user to a group", description = "Administrators only.")
    @PostMapping(path = "/{groupId}/members", version = "1")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupMemberResponse addMember(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID groupId,
            @Valid @RequestBody AddGroupMemberRequest request) {
        return groupService.addMember(principal, groupId, request);
    }

    @Operation(summary = "Remove a user from a group", description = "Administrators only. No error if the user is not a member.")
    @DeleteMapping(path = "/{groupId}/members/{userId}", version = "1")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID groupId, @PathVariable UUID userId) {
        groupService.removeMember(principal, groupId, userId);
    }
}