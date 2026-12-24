package FrenchGuide.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import FrenchGuide.auth.AuthDtos.AuthResponse;
import FrenchGuide.auth.AuthDtos.LoginRequest;
import FrenchGuide.auth.AuthDtos.RegisterRequest;
import FrenchGuide.entity.postgres.RefreshToken;
import FrenchGuide.entity.postgres.User;
import FrenchGuide.repository.postgres.RefreshTokenRepository;
import FrenchGuide.repository.postgres.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AuthServiceTests {

	private UserRepository users;
	private RefreshTokenRepository tokens;
	private TokenBlacklist blacklist;
	private AuthService service;
	private User saved;
	private RefreshToken lastToken;

	@BeforeEach
	void setUp() {
		users = mock(UserRepository.class);
		tokens = mock(RefreshTokenRepository.class);
		blacklist = mock(TokenBlacklist.class);
		JwtTokenService jwt = mock(JwtTokenService.class);
		when(jwt.createAccessToken(any())).thenReturn("access");
		when(jwt.accessTtlSeconds()).thenReturn(900L);
		when(users.saveAndFlush(any())).thenAnswer(call -> {
			saved = call.getArgument(0);
			saved.setId(1L);
			return saved;
		});
		when(tokens.save(any())).thenAnswer(call -> {
			lastToken = call.getArgument(0);
			return lastToken;
		});
		service = new AuthService(users, tokens, new BCryptPasswordEncoder(4), jwt, blacklist, Duration.ofDays(30), "boss@x.com");
	}

	@Test
	void registerNormalizesEmailAndHashesPassword() {
		service.register(new RegisterRequest("  Foo@Bar.COM ", "password123", "Foo"));
		assertEquals("foo@bar.com", saved.getEmail());
		assertNotEquals("password123", saved.getPasswordHash());
	}

	@Test
	void registerRejectsDuplicateEmail() {
		when(users.existsByEmail("a@b.com")).thenReturn(true);
		AuthException error = assertThrows(AuthException.class,
				() -> service.register(new RegisterRequest("a@b.com", "password123", null)));
		assertEquals(409, error.getStatus().value());
	}

	@Test
	void loginFailsForWrongPasswordAndUnknownEmail() {
		service.register(new RegisterRequest("a@b.com", "password123", null));
		when(users.findByEmail("a@b.com")).thenReturn(Optional.of(saved));
		when(users.findByEmail("x@b.com")).thenReturn(Optional.empty());
		assertThrows(AuthException.class, () -> service.login(new LoginRequest("a@b.com", "wrong")));
		assertThrows(AuthException.class, () -> service.login(new LoginRequest("x@b.com", "password123")));
		AuthResponse ok = service.login(new LoginRequest("a@b.com", "password123"));
		assertEquals("access", ok.accessToken());
	}

	@Test
	void refreshRotatesTokenAndKeepsFamily() {
		AuthResponse first = service.register(new RegisterRequest("a@b.com", "password123", null));
		RefreshToken stored = lastToken;
		when(tokens.findByTokenHashForUpdate(AuthService.hash(first.refreshToken()))).thenReturn(Optional.of(stored));
		when(users.findById(1L)).thenReturn(Optional.of(saved));

		AuthResponse second = service.refresh(first.refreshToken());

		assertTrue(stored.isRevoked());
		assertNotEquals(first.refreshToken(), second.refreshToken());
		assertEquals(stored.getFamilyId(), lastToken.getFamilyId());
	}

	@Test
	void reusedRefreshTokenRevokesWholeFamily() {
		AuthResponse first = service.register(new RegisterRequest("a@b.com", "password123", null));
		RefreshToken stored = lastToken;
		stored.setRevoked(true);
		when(tokens.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(stored));

		assertThrows(AuthException.class, () -> service.refresh(first.refreshToken()));
		verify(tokens).revokeFamily(stored.getFamilyId());
	}

	@Test
	void logoutBlacklistsAccessTokenAndRevokesRefreshFamily() {
		AuthResponse first = service.register(new RegisterRequest("a@b.com", "password123", null));
		RefreshToken stored = lastToken;
		when(tokens.findByTokenHashForUpdate(AuthService.hash(first.refreshToken()))).thenReturn(Optional.of(stored));
		Instant exp = Instant.now().plusSeconds(60);

		service.logout(1L, "jti-1", exp, first.refreshToken());

		verify(blacklist).revoke("jti-1", exp);
		verify(tokens).revokeFamily(stored.getFamilyId());
	}
}
