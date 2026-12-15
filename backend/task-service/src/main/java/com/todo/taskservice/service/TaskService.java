package com.todo.taskservice.service;

import com.todo.taskservice.domain.Priority;
import com.todo.taskservice.domain.Task;
import com.todo.taskservice.dto.TaskRequest;
import com.todo.taskservice.dto.TaskResponse;
import com.todo.taskservice.mapper.TaskMapper;
import com.todo.taskservice.repository.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TaskService {

    private final TaskRepository repository;
    private final TaskMapper mapper;

    public List<TaskResponse> findAll(Long userId) {
        return repository.findByUserIdOrderByCompletedAscDeadlineAscCreatedAtDesc(userId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    public TaskResponse findOne(Long userId, Long id) {
        return mapper.toResponse(load(userId, id));
    }

    public TaskResponse create(Long userId, TaskRequest request) {
        Task task = new Task();
        task.setUserId(userId);
        mapper.apply(request, task);
        task.setPriority(Priority.LOW);
        return mapper.toResponse(repository.save(task));
    }

    public TaskResponse update(Long userId, Long id, TaskRequest request) {
        Task task = load(userId, id);
        mapper.apply(request, task);
        return mapper.toResponse(repository.save(task));
    }

    public TaskResponse complete(Long userId, Long id) {
        Task task = load(userId, id);
        task.setCompleted(true);
        return mapper.toResponse(repository.save(task));
    }

    public void delete(Long userId, Long id) {
        repository.delete(load(userId, id));
    }

    /** A task of another user is reported as "not found" so ids of other users are not revealed. */
    private Task load(Long userId, Long id) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(() -> new TaskNotFoundException(id));
    }
}
