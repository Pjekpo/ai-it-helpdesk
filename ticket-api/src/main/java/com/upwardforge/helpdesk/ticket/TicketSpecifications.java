package com.upwardforge.helpdesk.ticket;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** Builds the WHERE clause for ticket search. A filter that is null is left out of the query. */
final class TicketSpecifications {

    private static final char ESCAPE = '\\';

    private TicketSpecifications() {
    }

    static Specification<Ticket> matching(TicketStatus status, TicketPriority priority, TicketCategory category,
                                          String text) {
        return (root, query, cb) -> {
            List<Predicate> filters = new ArrayList<>();
            if (status != null) {
                filters.add(cb.equal(root.get("status"), status));
            }
            if (priority != null) {
                filters.add(cb.equal(root.get("priority"), priority));
            }
            if (category != null) {
                filters.add(cb.equal(root.get("category"), category));
            }
            if (text != null && !text.isBlank()) {
                String pattern = "%" + escapeLike(text.strip().toLowerCase(Locale.ROOT)) + "%";
                filters.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern, ESCAPE),
                        cb.like(cb.lower(root.get("description")), pattern, ESCAPE)));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
    }

    /** Makes % and _ in the search text match literally, not as wildcards. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
