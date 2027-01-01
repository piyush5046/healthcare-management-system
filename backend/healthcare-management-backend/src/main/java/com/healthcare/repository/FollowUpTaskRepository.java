package com.healthcare.repository;

import com.healthcare.entity.FollowUpTask;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FollowUpTaskRepository extends JpaRepository<FollowUpTask, Long> {
    List<FollowUpTask> findByAppointmentIdOrderByDueDateAscIdAsc(Long appointmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select task from FollowUpTask task where task.id = :taskId and task.appointment.id = :appointmentId")
    Optional<FollowUpTask> findByIdAndAppointmentIdForUpdate(@Param("taskId") Long taskId,
                                                             @Param("appointmentId") Long appointmentId);

    @Query("select task.id from FollowUpTask task where task.status = :status " +
            "and task.dueDate <= :date and task.dueReminderSentAt is null order by task.dueDate, task.id")
    List<Long> findDueReminderIds(@Param("status") FollowUpTask.Status status,
                                  @Param("date") LocalDate date, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select task from FollowUpTask task where task.id = :id")
    Optional<FollowUpTask> findByIdForUpdate(@Param("id") Long id);
}
