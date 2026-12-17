package FrenchGuide.auth;

import java.time.Instant;

import FrenchGuide.entity.postgres.RevokedAccessToken;
import FrenchGuide.repository.postgres.RevokedAccessTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenBlacklist {

	private final RevokedAccessTokenRepository repository;

	public TokenBlacklist(RevokedAccessTokenRepository repository) {
		this.repository = repository;
	}

	public boolean isRevoked(String jti) {
		return jti != null && repository.existsById(jti);
	}

	@Transactional
	public void revoke(String jti, Instant expiresAt) {
		if (jti != null && !repository.existsById(jti)) {
			repository.save(new RevokedAccessToken(jti, expiresAt));
		}
	}
}
