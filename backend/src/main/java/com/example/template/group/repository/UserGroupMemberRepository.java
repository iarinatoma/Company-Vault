package com.example.template.group.repository;

import com.example.template.group.model.UserGroupMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserGroupMemberRepository extends JpaRepository<UserGroupMember, UUID> {

    List<UserGroupMember> findAllByGroupId(UUID groupId);

    List<UserGroupMember> findAllByUserId(UUID userId);

    Optional<UserGroupMember> findByGroupIdAndUserId(UUID groupId, UUID userId);

    boolean existsByGroupIdAndUserId(UUID groupId, UUID userId);

    long countByGroupId(UUID groupId);

    void deleteAllByGroupId(UUID groupId);
}