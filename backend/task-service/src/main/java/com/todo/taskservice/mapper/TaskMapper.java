package com.todo.taskservice.mapper;

import com.todo.taskservice.domain.Task;
import com.todo.taskservice.dto.TaskRequest;
import com.todo.taskservice.dto.TaskResponse;
import org.springframework.stereotype.Component;

@Component
public class TaskMapper {

    public TaskResponse toResponse(Task task) {
        return new TaskResponse(task.getId(), task.getUserId(), task.getTitle(), task.getDescription(),
                task.getDeadline(), task.getPriority(), task.isCompleted(), task.getCreatedAt(), task.getUpdatedAt());
    }

    /** Copies the user-editable fields from the request onto the entity. */
    public void apply(TaskRequest request, Task task) {
        task.setTitle(request.title().strip());
        task.setDescription(request.description() == null || request.description().isBlank() ? null : request.description().strip());
        task.setDeadline(request.deadline());
    }
}
