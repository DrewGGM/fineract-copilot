package io.github.drewggm.fineractcopilot.portal;

import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

/**
 * @param clientId the Fineract client the portal and its chat serve. Every tool reads this borrower's data only.
 * @param timeZone the Fineract tenant's time zone, which dates loan applications and simulations.
 * @param allowedOrigin the sites that may call the MCP server from another origin: one origin, a comma separated
 *     list, or {@code *}. Empty while the portal and the server share one origin.
 * @param siteKey the public TensorPass site key ({@code tpk_...}). Empty runs the chat without one, through AI Wallet.
 */
@ConfigurationProperties("portal")
public record PortalProperties(long clientId, ZoneId timeZone, String allowedOrigin, String siteKey) {

	public PortalProperties {
		Assert.isTrue(clientId > 0, "PORTAL_CLIENT_ID must be a Fineract client id");
		Assert.notNull(timeZone, "PORTAL_TIME_ZONE is required");
	}

}
