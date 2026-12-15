package com.todo.taskservice.dto;

import com.todo.taskservice.domain.Priority;

import java.time.Instant;
import java.time.LocalDate;

public record TaskResponse(
        Long id,
        Long userId,
        String title,
        String description,
        LocalDate deadline,
        Priority priority,
        boolean completed,
        Instant createdAt,
        Instant updatedAt) {
}
