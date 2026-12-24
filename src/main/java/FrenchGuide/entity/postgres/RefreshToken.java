package FrenchGuide.entity.postgres;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Refresh token lưu dạng hash SHA-256; token gốc chỉ trả cho client một lần. */
@Entity
@Table(name = "refresh_tokens", indexes = {
		@Index(name = "idx_refresh_family", columnList = "family_id"),
		@Index(name = "idx_refresh_user", columnList = "user_id")
})
@Getter
@Setter
@NoArgsConstructor
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "token_hash", nullable = false, unique = true, length = 64)
	private String tokenHash;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	/** Mọi token sinh ra từ cùng một lần đăng nhập dùng chung family để thu hồi hàng loạt. */
	@Column(name = "family_id", nullable = false, length = 36)
	private String familyId;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(nullable = false)
	private boolean revoked;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt = Instant.now();
}
