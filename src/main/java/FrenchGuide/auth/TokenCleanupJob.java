package FrenchGuide.auth;

import java.time.Instant;

import FrenchGuide.repository.postgres.RefreshTokenRepository;
import FrenchGuide.repository.postgres.RevokedAccessTokenRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class TokenCleanupJob {

	private final RefreshTokenRepository refreshTokens;
	private final RevokedAccessTokenRepository revokedTokens;

	public TokenCleanupJob(RefreshTokenRepository refreshTokens, RevokedAccessTokenRepository revokedTokens) {
		this.refreshTokens = refreshTokens;
		this.revokedTokens = revokedTokens;
	}

	@Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
	@Transactional
	public void purgeExpired() {
		Instant now = Instant.now();
		refreshTokens.deleteExpired(now);
		revokedTokens.deleteExpired(now);
	}
}
