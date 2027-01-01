package com.healthcare.controller;

import com.healthcare.entity.FollowUpTask;
import com.healthcare.service.FollowUpTaskService;
import com.healthcare.service.FollowUpTaskService.FollowUpTaskResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/appointments/{appointmentId}/follow-up-tasks")
@PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
public class FollowUpTaskController {
    private final FollowUpTaskService tasks;

    public FollowUpTaskController(FollowUpTaskService tasks) {
        this.tasks = tasks;
    }

    public record FollowUpTaskRequest(@NotBlank @Size(max = 200) String title,
                                      @Size(max = 2000) String description,
                                      @NotNull LocalDate dueDate) { }

    public record FollowUpTaskStatusRequest(@NotNull FollowUpTask.Status status) { }

    @GetMapping
    public List<FollowUpTaskResponse> list(@PathVariable Long appointmentId, Authentication auth) {
        return tasks.list(appointmentId, auth);
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public FollowUpTaskResponse create(@PathVariable Long appointmentId,
                                      @Valid @RequestBody FollowUpTaskRequest request,
                                      Authentication auth) {
        return tasks.create(appointmentId, request.title(), request.description(), request.dueDate(), auth);
    }

    @PatchMapping("/{taskId}/status")
    public FollowUpTaskResponse changeStatus(@PathVariable Long appointmentId, @PathVariable Long taskId,
                                             @Valid @RequestBody FollowUpTaskStatusRequest request,
                                             Authentication auth) {
        return tasks.changeStatus(appointmentId, taskId, request.status(), auth);
    }
}
