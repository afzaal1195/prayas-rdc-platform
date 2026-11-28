package com.prayas.platform.admin;

import com.prayas.platform.audit.AuditLog;
import com.prayas.platform.audit.AuditLogRepository;
import com.prayas.platform.authority.AuthorityContact;
import com.prayas.platform.authority.AuthorityContactRepository;
import com.prayas.platform.tour.TourInterestRepository;
import com.prayas.platform.user.AppUser;
import com.prayas.platform.venue.Venue;
import com.prayas.platform.venue.VenueRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
public class AdminVenueService {

    private final VenueRepository venues;
    private final AuthorityContactRepository authorities;
    private final TourInterestRepository tourInterests;
    private final AuditLogRepository auditLogs;

    public AdminVenueService(VenueRepository venues, AuthorityContactRepository authorities,
                             TourInterestRepository tourInterests, AuditLogRepository auditLogs) {
        this.venues = venues;
        this.authorities = authorities;
        this.tourInterests = tourInterests;
        this.auditLogs = auditLogs;
    }

    @Transactional(readOnly = true)
    public List<AdminVenueView> list() {
        return venues.findAllByOrderByNameAsc().stream().map(AdminVenueView::from).toList();
    }

    @Transactional
    public AdminVenueView create(AdminVenueRequest request, AppUser actor) {
        Venue venue = new Venue(request.name().trim(), request.venueType());
        apply(venue, request);
        Venue saved = venues.save(venue);
        audit(actor, "VENUE_CREATED", saved.getId(), saved.getName());
        return AdminVenueView.from(saved);
    }

    @Transactional
    public AdminVenueView update(Long id, AdminVenueRequest request, AppUser actor) {
        Venue venue = venues.findById(id).orElseThrow(() -> new NoSuchElementException("Venue not found."));
        apply(venue, request);
        audit(actor, "VENUE_UPDATED", id, venue.getName());
        return AdminVenueView.from(venue);
    }

    /**
     * A venue that any tour request has picked is part of that request's
     * history, so it can't be deleted -- mark it inactive instead (schools
     * can no longer choose it, and the history stays).
     */
    @Transactional
    public void delete(Long id, AppUser actor) {
        Venue venue = venues.findById(id).orElseThrow(() -> new NoSuchElementException("Venue not found."));
        long uses = tourInterests.countUsesOfVenue(id);
        if (uses > 0) {
            throw new IllegalStateException("\"" + venue.getName() + "\" was chosen in " + uses
                    + (uses == 1 ? " tour request" : " tour requests")
                    + ", so it can't be deleted without erasing that history. Mark it inactive instead -- "
                    + "schools can no longer pick it, and the history stays.");
        }
        try {
            venues.delete(venue);
            venues.flush();
            audit(actor, "VENUE_DELETED", id, venue.getName());
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException("\"" + venue.getName() + "\" is still referenced by other records, "
                    + "so it can't be deleted. Mark it inactive instead.");
        }
    }

    private void audit(AppUser actor, String action, Long venueId, String name) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", name);
        auditLogs.save(AuditLog.byUser(actor.getId(), action, "Venue", venueId, details));
    }

    private void apply(Venue venue, AdminVenueRequest r) {
        venue.setName(r.name().trim());
        venue.setVenueType(r.venueType());
        venue.setDepartment(blankToNull(r.department()));
        venue.setCapacity(r.capacity());
        venue.setRequiresApproval(r.requiresApproval());
        venue.setPublicVisible(r.publicVisible());
        venue.setActive(r.active());
        venue.setDescription(blankToNull(r.description()));
        if (r.authorityContactId() == null) {
            venue.setAuthorityContact(null);
        } else {
            AuthorityContact authority = authorities.findById(r.authorityContactId())
                    .orElseThrow(() -> new IllegalArgumentException("That authority contact no longer exists."));
            venue.setAuthorityContact(authority);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
