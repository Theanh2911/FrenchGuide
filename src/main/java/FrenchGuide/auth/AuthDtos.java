package FrenchGuide.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

	private AuthDtos() {
	}

	public record RegisterRequest(
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(min = 8, max = 72) String password,
			@Size(max = 100) String displayName) {
	}

	public record LoginRequest(@NotBlank String email, @NotBlank String password) {
	}

	public record RefreshRequest(@NotBlank String refreshToken) {
	}

	/** refreshToken tùy chọn: nếu gửi kèm, token đó (và cả family) cũng bị thu hồi. */
	public record LogoutRequest(String refreshToken) {
	}

	public record AuthResponse(String accessToken, String refreshToken, String tokenType, long expiresIn) {
	}
}
