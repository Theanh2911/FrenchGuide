package FrenchGuide.repository.mongo;

import FrenchGuide.entity.mongo.Topic;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface TopicRepository extends MongoRepository<Topic, String> {
}
