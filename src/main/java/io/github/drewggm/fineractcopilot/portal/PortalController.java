package io.github.drewggm.fineractcopilot.portal;

import io.github.drewggm.fineractcopilot.fineract.FineractException;
import io.github.drewggm.fineractcopilot.portal.PortalViews.Portal;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The portal page's API: the borrower and their loans, and the page's settings.
 */
@RestController
class PortalController {

	private final BorrowerPortal portal;

	private final PortalProperties properties;

	PortalController(BorrowerPortal portal, PortalProperties properties) {
		this.portal = portal;
		this.properties = properties;
	}

	@GetMapping("/api/portal")
	Portal portal() {
		return new Portal(portal.profile(), portal.loans());
	}

	// The site key lives in the environment, not in the built page, so the page reads it at run time.
	@GetMapping("/api/config")
	PageConfig config() {
		String key = properties.siteKey();
		return new PageConfig(StringUtils.hasText(key) ? key.trim() : null);
	}

	@ExceptionHandler(FineractException.class)
	ProblemDetail fineractFailed(FineractException failure) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, failure.getMessage());
	}

	record PageConfig(String siteKey) {
	}

}
