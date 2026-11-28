package com.prayas.platform.admin;

import com.prayas.platform.audit.AuditLog;
import com.prayas.platform.audit.AuditLogRepository;
import com.prayas.platform.authority.AuthorityContact;
import com.prayas.platform.authority.AuthorityContactRepository;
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
import java.util.stream.Collectors;

/**
 * A contact can be deleted only while nothing points at it: no venue may
 * still name it as its approver. A contact that has been used is better
 * deactivated, so that the record of who was asked survives.
 */
@Service
public class AdminAuthorityService {

    private final AuthorityContactRepository authorities;
    private final VenueRepository venues;
    private final AuditLogRepository auditLogs;

    public AdminAuthorityService(AuthorityContactRepository authorities, VenueRepository venues,
                                 AuditLogRepository auditLogs) {
        this.authorities = authorities;
        this.venues = venues;
        this.auditLogs = auditLogs;
    }

    @Transactional(readOnly = true)
    public List<AuthorityView> list() {
        return authorities.findAllByOrderByNameAsc().stream().map(AuthorityView::from).toList();
    }

    @Transactional
    public AuthorityView create(AuthorityRequest request, AppUser actor) {
        AuthorityContact authority = new AuthorityContact(request.name().trim());
        apply(authority, request);
        AuthorityContact saved = authorities.save(authority);
        audit(actor, "AUTHORITY_CONTACT_CREATED", saved.getId(), saved.getName());
        return AuthorityView.from(saved);
    }

    @Transactional
    public AuthorityView update(Long id, AuthorityRequest request, AppUser actor) {
        AuthorityContact authority = authorities.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Authority contact not found."));
        apply(authority, request);
        audit(actor, "AUTHORITY_CONTACT_UPDATED", id, authority.getName());
        return AuthorityView.from(authority);
    }

    @Transactional
    public void delete(Long id, AppUser actor) {
        AuthorityContact authority = authorities.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Authority contact not found."));
        List<Venue> using = venues.findUsingAuthority(id);
        if (!using.isEmpty()) {
            String names = using.stream().limit(5).map(Venue::getName).collect(Collectors.joining(", "));
            String more = using.size() > 5 ? " and " + (using.size() - 5) + " more" : "";
            throw new IllegalStateException("\"" + authority.getName() + "\" is still the approver for: " + names + more
                    + ". Choose a different approver for those venues first, or mark this contact inactive instead.");
        }
        try {
            authorities.delete(authority);
            authorities.flush();
            audit(actor, "AUTHORITY_CONTACT_DELETED", id, authority.getName());
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException("\"" + authority.getName() + "\" is still referenced by other records, "
                    + "so it can't be deleted. Mark it inactive instead.");
        }
    }

    private void audit(AppUser actor, String action, Long contactId, String name) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", name);
        auditLogs.save(AuditLog.byUser(actor.getId(), action, "AuthorityContact", contactId, details));
    }

    private void apply(AuthorityContact a, AuthorityRequest r) {
        a.setName(r.name().trim());
        a.setOffice(blankToNull(r.office()));
        a.setPhone(blankToNull(r.phone()));
        a.setEmail(blankToNull(r.email()));
        a.setOfficeHours(blankToNull(r.officeHours()));
        a.setPreferredContact(blankToNull(r.preferredContact()));
        a.setNotes(blankToNull(r.notes()));
        a.setActive(r.active());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
