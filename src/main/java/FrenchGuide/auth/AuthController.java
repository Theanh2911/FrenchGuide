package FrenchGuide.auth;

import FrenchGuide.auth.AuthDtos.AuthResponse;
import FrenchGuide.auth.AuthDtos.LoginRequest;
import FrenchGuide.auth.AuthDtos.LogoutRequest;
import FrenchGuide.auth.AuthDtos.RefreshRequest;
import FrenchGuide.auth.AuthDtos.RegisterRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService authService;

	public AuthController(AuthService authService) {
		this.authService = authService;
	}

	@PostMapping("/register")
	public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
	}

	@PostMapping("/login")
	public AuthResponse login(@Valid @RequestBody LoginRequest request) {
		return authService.login(request);
	}

	@PostMapping("/refresh")
	public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
		return authService.refresh(request.refreshToken());
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt,
			@RequestBody(required = false) LogoutRequest request) {
		if (jwt == null) {
			return ResponseEntity.noContent().build(); // chế độ dev không xác thực
		}
		authService.logout(Long.valueOf(jwt.getSubject()), jwt.getId(), jwt.getExpiresAt(),
				request != null ? request.refreshToken() : null);
		return ResponseEntity.noContent().build();
	}
}
