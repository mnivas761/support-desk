package com.supportdesk.ticket;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {

    @EntityGraph(attributePaths = "customer")
    List<Ticket> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "customer")
    List<Ticket> findByStatusOrderByCreatedAtDesc(TicketStatus status);

    @EntityGraph(attributePaths = "customer")
    List<Ticket> findByCustomer_IdOrderByCreatedAtDesc(UUID customerId);

    @EntityGraph(attributePaths = "customer")
    List<Ticket> findByCustomer_IdAndStatusOrderByCreatedAtDesc(UUID customerId, TicketStatus status);

    @EntityGraph(attributePaths = "customer")
    Optional<Ticket> findWithCustomerById(UUID id);
}
