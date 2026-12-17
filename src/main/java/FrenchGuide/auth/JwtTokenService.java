package FrenchGuide.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import FrenchGuide.entity.postgres.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

	private final JwtEncoder encoder;
	private final String issuer;
	private final String audience;
	private final Duration accessTtl;

	public JwtTokenService(JwtEncoder encoder,
			@Value("${app.security.jwt.issuer}") String issuer,
			@Value("${app.security.jwt.audience}") String audience,
			@Value("${app.security.jwt.access-ttl:PT15M}") Duration accessTtl) {
		this.encoder = encoder;
		this.issuer = issuer;
		this.audience = audience;
		this.accessTtl = accessTtl;
	}

	public String createAccessToken(User user) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(issuer)
				.audience(List.of(audience))
				.subject(String.valueOf(user.getId()))
				.issuedAt(now)
				.expiresAt(now.plus(accessTtl))
				.id(UUID.randomUUID().toString())
				.claim("roles", List.of(user.getRole().name()))
				.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
				.getTokenValue();
	}

	public long accessTtlSeconds() {
		return accessTtl.toSeconds();
	}
}
