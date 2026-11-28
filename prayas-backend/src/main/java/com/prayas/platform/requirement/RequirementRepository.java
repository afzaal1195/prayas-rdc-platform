package com.prayas.platform.requirement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface RequirementRepository extends JpaRepository<Requirement, Long> {

    @Query("select r from Requirement r where r.programme.id = :programmeId and r.kind = :kind")
    Optional<Requirement> findByProgrammeIdAndKind(@Param("programmeId") Long programmeId,
                                                     @Param("kind") RequirementKind kind);

    @Query("select r from Requirement r where r.programme.id = :programmeId")
    List<Requirement> findByProgrammeId(@Param("programmeId") Long programmeId);

    /** Every task of the given tours, with its domain loaded. */
    @Query("select r from Requirement r join fetch r.domain where r.programme.id in :programmeIds")
    List<Requirement> findByProgrammeIds(@Param("programmeIds") java.util.Collection<Long> programmeIds);

    /** A domain's tasks, with the domain loaded (open-in-view is off, so lazy reads fail after the query). */
    @Query("select r from Requirement r join fetch r.domain where r.domain.id = :domainId")
    List<Requirement> findByDomainId(@Param("domainId") Long domainId);

    @Query("select r from Requirement r join fetch r.domain where r.domain.id = :domainId and r.status = :status")
    List<Requirement> findByDomainIdAndStatus(@Param("domainId") Long domainId,
                                              @Param("status") RequirementStatus status);
}