package com.todo.taskservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Body of POST /tasks and PUT /tasks/{id}. */
public record TaskRequest(
        @NotBlank @Size(max = 100) String title,
        @Size(max = 1000) String description,
        LocalDate deadline) {
}
