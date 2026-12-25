package io.github.drewggm.fineractcopilot;

import java.time.ZoneId;

import io.github.drewggm.fineractcopilot.fineract.FineractProperties;
import io.github.drewggm.fineractcopilot.portal.PortalProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Without Fineract's address and credentials, or a borrower to serve, the portal refuses to start.
 */
class RequiredSettingsTest {

	@Test
	void aMissingFineractSettingIsRefused() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new FineractProperties(null, "default", "portal", "secret"))
			.withMessage("FINERACT_URL is required");
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new FineractProperties("http://fineract.test", "default", "portal", " "))
			.withMessage("FINERACT_PASSWORD is required");
	}

	@Test
	void aClientIdThatIsNotAFineractIdIsRefused() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new PortalProperties(0, ZoneId.of("America/Bogota"), "", ""))
			.withMessage("PORTAL_CLIENT_ID must be a Fineract client id");
	}

}
