package com.example.template.group.model;

import com.example.template.shared.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One user in one group. Plain UUID columns; the foreign keys (with ON DELETE CASCADE) live in
 * Liquibase, so deleting the group or the user also removes the membership.
 */
@Entity
@Table(name = "user_group_members")
@Getter
@Setter
@NoArgsConstructor
public class UserGroupMember extends BaseEntity {

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;
}