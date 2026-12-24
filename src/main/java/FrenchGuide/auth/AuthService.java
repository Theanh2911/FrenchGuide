package FrenchGuide.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

import FrenchGuide.auth.AuthDtos.AuthResponse;
import FrenchGuide.auth.AuthDtos.LoginRequest;
import FrenchGuide.auth.AuthDtos.RegisterRequest;
import FrenchGuide.entity.postgres.RefreshToken;
import FrenchGuide.entity.postgres.Role;
import FrenchGuide.entity.postgres.User;
import FrenchGuide.repository.postgres.RefreshTokenRepository;
import FrenchGuide.repository.postgres.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	private static final SecureRandom RANDOM = new SecureRandom();

	private final UserRepository users;
	private final RefreshTokenRepository refreshTokens;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService jwt;
	private final TokenBlacklist blacklist;
	private final Duration refreshTtl;
	private final String dummyHash;
	private final Set<String> adminEmails;

	public AuthService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder,
			JwtTokenService jwt, TokenBlacklist blacklist,
			@Value("${app.security.jwt.refresh-ttl:P30D}") Duration refreshTtl,
			@Value("${app.security.admin-emails:}") String adminEmails) {
		this.adminEmails = Arrays.stream(adminEmails.split(",")).map(String::trim)
				.filter(e -> !e.isEmpty()).map(e -> e.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
		this.users = users;
		this.refreshTokens = refreshTokens;
		this.passwordEncoder = passwordEncoder;
		this.jwt = jwt;
		this.blacklist = blacklist;
		this.refreshTtl = refreshTtl;
		// Dùng để so khớp giả khi email không tồn tại, tránh lộ email qua thời gian phản hồi.
		this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
	}

	@Transactional
	public AuthResponse register(RegisterRequest request) {
		String email = normalize(request.email());
		if (users.existsByEmail(email)) {
			throw emailTaken();
		}
		User user = new User();
		user.setEmail(email);
		user.setPasswordHash(passwordEncoder.encode(request.password()));
		user.setDisplayName(request.displayName());
		user.setRole(adminEmails.contains(email) ? Role.ADMIN : Role.USER);
		try {
			user = users.saveAndFlush(user);
		}
		catch (DataIntegrityViolationException exception) {
			throw emailTaken();
		}
		return issue(user, UUID.randomUUID().toString());
	}

	@Transactional
	public AuthResponse login(LoginRequest request) {
		User user = users.findByEmail(normalize(request.email())).orElse(null);
		boolean matches = passwordEncoder.matches(request.password(),
				user != null ? user.getPasswordHash() : dummyHash);
		if (user == null || !matches) {
			throw new AuthException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
		}
		return issue(user, UUID.randomUUID().toString());
	}

	/**
	 * Xoay vòng refresh token: token cũ bị thu hồi, token mới được cấp. Nếu một token đã thu hồi bị
	 * dùng lại (dấu hiệu bị đánh cắp) thì cả family bị thu hồi.
	 */
	@Transactional(noRollbackFor = AuthException.class)
	public AuthResponse refresh(String rawToken) {
		RefreshToken token = refreshTokens.findByTokenHashForUpdate(hash(rawToken))
				.orElseThrow(AuthService::invalidRefresh);
		if (token.isRevoked()) {
			refreshTokens.revokeFamily(token.getFamilyId());
			throw invalidRefresh();
		}
		if (token.getExpiresAt().isBefore(Instant.now())) {
			throw invalidRefresh();
		}
		User user = users.findById(token.getUserId()).orElseThrow(AuthService::invalidRefresh);
		token.setRevoked(true);
		return issue(user, token.getFamilyId());
	}

	@Transactional
	public void logout(Long userId, String accessJti, Instant accessExpiresAt, String rawRefreshToken) {
		blacklist.revoke(accessJti, accessExpiresAt);
		if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
			refreshTokens.findByTokenHashForUpdate(hash(rawRefreshToken))
					.filter(token -> token.getUserId().equals(userId))
					.ifPresent(token -> refreshTokens.revokeFamily(token.getFamilyId()));
		}
	}

	private AuthResponse issue(User user, String familyId) {
		String raw = randomToken();
		RefreshToken entity = new RefreshToken();
		entity.setTokenHash(hash(raw));
		entity.setUserId(user.getId());
		entity.setFamilyId(familyId);
		entity.setExpiresAt(Instant.now().plus(refreshTtl));
		refreshTokens.save(entity);
		return new AuthResponse(jwt.createAccessToken(user), raw, "Bearer", jwt.accessTtlSeconds());
	}

	private static String normalize(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	private static String randomToken() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	static String hash(String raw) {
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	private static AuthException invalidRefresh() {
		return new AuthException(HttpStatus.UNAUTHORIZED, "Invalid or expired refresh token");
	}

	private static AuthException emailTaken() {
		return new AuthException(HttpStatus.CONFLICT, "Email is already registered");
	}
}
