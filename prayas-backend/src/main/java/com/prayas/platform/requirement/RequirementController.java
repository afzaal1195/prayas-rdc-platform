package com.prayas.platform.requirement;

import com.prayas.platform.auth.AccessService;
import com.prayas.platform.auth.CurrentUser;
import com.prayas.platform.user.AppUser;
import jakarta.validation.Valid;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/v1/requirements")
public class RequirementController {

    private final RequirementRepository requirementRepository;
    private final AccessService accessService;

    public RequirementController(RequirementRepository requirementRepository,
                                  AccessService accessService) {
        this.requirementRepository = requirementRepository;
        this.accessService = accessService;
    }

    // Read access is limited to Lead / Faculty In-charge and members of the
    // requested domain (AccessService.canViewDomain), so one domain cannot
    // read another's tasks by changing domainId.
    @GetMapping
    @PreAuthorize("@access.canViewDomain(#domainId)")
    public List<RequirementView> list(@RequestParam Long domainId,
                                       @RequestParam(required = false) RequirementStatus status) {
        List<Requirement> requirements = status != null
                ? requirementRepository.findByDomainIdAndStatus(domainId, status)
                : requirementRepository.findByDomainId(domainId);
        return requirements.stream().map(RequirementView::from).toList();
    }

    // Transactional: with open-in-view off, the requirement's lazy domain can only be
    // read, and the status change only saved, while a transaction is open.
    @Transactional
    @PatchMapping("/{id}")
    public RequirementView update(@PathVariable Long id,
                                   @Valid @RequestBody RequirementUpdate update,
                                   @CurrentUser AppUser actor) {
        Requirement requirement = requirementRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Requirement " + id + " not found"));

        // Checked here rather than in @PreAuthorize, since the rule needs the
        // requirement's own domain code, which isn't available until after
        // the load -- @PreAuthorize only sees the path/body before the method runs.
        if (!accessService.canUpdateRequirement(requirement.getDomain().getCode())) {
            throw new AccessDeniedException("Not authorized to update this domain's requirements");
        }

        requirement.updateStatus(update.status(), actor);
        return RequirementView.from(requirement);
    }
}
