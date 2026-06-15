package space.harbour.cloud.payments;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for BulkRequest.
 * Spring generates all SQL automatically — no boilerplate needed.
 */
public interface BulkRequestRepository extends JpaRepository<BulkRequest, String> {
}
