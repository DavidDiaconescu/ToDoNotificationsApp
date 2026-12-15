package com.todo.taskservice.repository;

import com.todo.taskservice.domain.Task;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long> {

    /** Open tasks first, then by deadline (no deadline last), newest first. */
    List<Task> findByUserIdOrderByCompletedAscDeadlineAscCreatedAtDesc(Long userId);

    Optional<Task> findByIdAndUserId(Long id, Long userId);
}
