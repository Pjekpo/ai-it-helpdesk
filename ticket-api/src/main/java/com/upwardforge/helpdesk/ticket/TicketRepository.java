package com.upwardforge.helpdesk.ticket;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Spring Data writes the implementation. JpaSpecificationExecutor adds findAll(Specification, Pageable),
 * which the search endpoint uses to combine optional filters.
 */
public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {
}
