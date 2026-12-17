package FrenchGuide.config;

import java.util.List;

import FrenchGuide.entity.mongo.Grammar;
import FrenchGuide.entity.mongo.ReviewLog;
import FrenchGuide.entity.mongo.Topic;
import FrenchGuide.entity.mongo.UserVocabulary;
import FrenchGuide.entity.mongo.Vocabulary;
import com.mongodb.MongoCommandException;
import com.mongodb.client.MongoDatabase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

@Component
public class MongoCollectionInitializer implements ApplicationRunner {

	private static final Logger LOGGER = LoggerFactory.getLogger(MongoCollectionInitializer.class);

	private static final int NAMESPACE_EXISTS = 48;

	private static final List<Class<?>> DOCUMENT_TYPES = List.of(
			Vocabulary.class, Grammar.class,
			Topic.class, UserVocabulary.class, ReviewLog.class);

	private final MongoTemplate mongoTemplate;

	public MongoCollectionInitializer(MongoTemplate mongoTemplate) {
		this.mongoTemplate = mongoTemplate;
	}

	@Override
	public void run(ApplicationArguments args) {
		MongoDatabase database = mongoTemplate.getDb();
		for (Class<?> documentType : DOCUMENT_TYPES) {
			String collectionName = mongoTemplate.getCollectionName(documentType);
			try {
				database.createCollection(collectionName);
			}
			catch (MongoCommandException exception) {
				// Another application instance or an earlier run may have created it.
				if (exception.getErrorCode() != NAMESPACE_EXISTS) {
					throw exception;
				}
			}
		}
		createVocabularyIndexes();
	}

	private void createVocabularyIndexes() {
		IndexOperations indexes = mongoTemplate.indexOps(Vocabulary.class);
		try {
			indexes.createIndex(new Index().named("uniq_word_pos_lang").unique()
					.on("normalized_word", Sort.Direction.ASC).on("part_of_speech", Sort.Direction.ASC)
					.on("language", Sort.Direction.ASC));
		}
		catch (RuntimeException exception) {
			// Thường do dữ liệu cũ đã trùng; cần dọn trùng rồi khởi động lại để tạo unique index.
			LOGGER.warn("Could not create unique index uniq_word_pos_lang: {}", exception.getMessage());
		}
		indexes.createIndex(new Index().named("idx_topics").on("topics", Sort.Direction.ASC));
		indexes.createIndex(new Index().named("idx_active_cefr").on("is_active", Sort.Direction.ASC)
				.on("cefr_level", Sort.Direction.ASC));
	}
}
