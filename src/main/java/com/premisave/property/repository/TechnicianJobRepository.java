package com.premisave.property.repository;

import com.premisave.property.entity.TechnicianJob;
import com.premisave.property.enums.JobStatus;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface TechnicianJobRepository extends MongoRepository<TechnicianJob, String> {

    List<TechnicianJob> findByCustomerUserIdOrderByCreatedAtDesc(String customerUserId);

    List<TechnicianJob> findByTechnicianUserIdOrderByCreatedAtDesc(String technicianUserId);

    long countByTechnicianUserIdAndStatusIn(String technicianUserId, Collection<JobStatus> statuses);

    List<TechnicianJob> findByTechnicianUserIdInAndStatusIn(Collection<String> technicianUserIds, Collection<JobStatus> statuses);

    boolean existsByMaintenanceIdAndStatusIn(String maintenanceId, Collection<JobStatus> statuses);

    boolean existsByCustomerUserIdAndTechnicianUserIdAndStatus(String customerUserId, String technicianUserId, JobStatus status);
}
