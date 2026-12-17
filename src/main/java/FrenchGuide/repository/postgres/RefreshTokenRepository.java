package FrenchGuide.repository.postgres;

import java.time.Instant;
import java.util.Optional;

import FrenchGuide.entity.postgres.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from RefreshToken t where t.tokenHash = :hash")
	Optional<RefreshToken> findByTokenHashForUpdate(String hash);

	@Modifying
	@Query("update RefreshToken t set t.revoked = true where t.familyId = :familyId")
	int revokeFamily(String familyId);

	@Modifying
	@Query("delete from RefreshToken t where t.expiresAt < :now")
	int deleteExpired(Instant now);
}
