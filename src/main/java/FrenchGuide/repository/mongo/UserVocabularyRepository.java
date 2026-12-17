package FrenchGuide.repository.mongo;

import FrenchGuide.entity.mongo.UserVocabulary;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface UserVocabularyRepository extends MongoRepository<UserVocabulary, String> {
}
