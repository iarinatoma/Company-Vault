package com.example.template.group.dto;

import java.util.UUID;

/** A group as other features show it in a picker: just its id and name. */
public record GroupOption(UUID id, String name) {}