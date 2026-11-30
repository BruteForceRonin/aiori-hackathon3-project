package com.adapteraspring.repository;

import com.adapteraspring.dto.TaskEventResponse;
import com.adapteraspring.entity.DialogEvents;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DialogEventRepository extends JpaRepository<DialogEvents, Long> {
    @Query("""
            select new com.adapteraspring.dto.TaskEventResponse(e.eventType, e.attempt, e.message)
            from DialogEvents e where e.taskId = :taskId order by e.eventId
            """)
    List<TaskEventResponse> findTaskEvents(@Param("taskId") UUID taskId);
}
