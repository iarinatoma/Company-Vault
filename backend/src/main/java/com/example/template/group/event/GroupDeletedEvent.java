package com.example.template.group.event;

import java.util.UUID;

/**
 * Published inside the deleting transaction, before the group row is removed: other features
 * clean up what they keep for this group (e.g. access grants given to the group).
 */
public record GroupDeletedEvent(UUID groupId) {}