package FrenchGuide.repository.mongo;

import FrenchGuide.entity.mongo.ReviewLog;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ReviewLogRepository extends MongoRepository<ReviewLog, String> {
}
