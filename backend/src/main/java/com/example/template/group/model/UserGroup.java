package com.example.template.group.model;

import com.example.template.shared.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

/** A group of users managed by the admin (spec 4.4/4.7), e.g. "Backend Team" or "DevOps". */
@Entity
@Table(name = "user_groups")
@Getter
@Setter
@NoArgsConstructor
public class UserGroup extends BaseEntity {

    /** Unique regardless of case (unique index on lower(name) in Liquibase). */
    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private @Nullable String description;

    @Column(name = "created_by")
    private @Nullable UUID createdBy;
}