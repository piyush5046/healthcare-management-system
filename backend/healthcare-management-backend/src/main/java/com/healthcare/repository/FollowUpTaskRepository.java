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

    @Query("select task from FollowUpTask task join fetch task.appointment appointment " +
            "join fetch appointment.doctor " +
            "where appointment.patient.id = :patientId and task.status in :statuses " +
            "order by task.dueDate, task.id")
    List<FollowUpTask> findActiveForPatient(@Param("patientId") Long patientId,
                                            @Param("statuses") List<FollowUpTask.Status> statuses,
                                            Pageable pageable);

    @Query("select task from FollowUpTask task join fetch task.appointment appointment " +
            "where appointment.patient.id = :patientId order by task.updatedAt desc, task.id desc")
    List<FollowUpTask> findTimelineForPatient(@Param("patientId") Long patientId, Pageable pageable);

    @Query("select task from FollowUpTask task join fetch task.appointment appointment " +
            "where appointment.doctor.user.id = :doctorUserId and (task.status = :needsHelp " +
            "or (task.status = :open and task.dueDate < :today)) " +
            "order by case when task.status = :needsHelp then 0 else 1 end, task.dueDate, task.id")
    List<FollowUpTask> findDoctorQueue(@Param("doctorUserId") Long doctorUserId,
                                       @Param("needsHelp") FollowUpTask.Status needsHelp,
                                       @Param("open") FollowUpTask.Status open,
                                       @Param("today") LocalDate today,
                                       Pageable pageable);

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
