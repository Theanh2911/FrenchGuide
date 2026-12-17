package FrenchGuide.entity.postgres;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Blacklist access token theo jti; bản ghi bị xóa sau khi token hết hạn. */
@Entity
@Table(name = "revoked_access_tokens")
@Getter
@Setter
@NoArgsConstructor
public class RevokedAccessToken {

	@Id
	@Column(length = 64)
	private String jti;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	public RevokedAccessToken(String jti, Instant expiresAt) {
		this.jti = jti;
		this.expiresAt = expiresAt;
	}
}
