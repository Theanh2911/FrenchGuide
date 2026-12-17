package FrenchGuide;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import FrenchGuide.config.MongoCollectionInitializer;
import FrenchGuide.entity.mongo.Grammar;
import FrenchGuide.entity.mongo.ReviewLog;
import FrenchGuide.entity.mongo.Topic;
import FrenchGuide.entity.mongo.UserVocabulary;
import FrenchGuide.entity.mongo.Vocabulary;
import FrenchGuide.entity.postgres.SrsProgress;
import FrenchGuide.entity.postgres.User;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.repository.MongoRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
		"spring.jpa.hibernate.ddl-auto=none",
		"spring.sql.init.mode=never"
})
class ApplicationTests {

	@Autowired
	private DataSource dataSource;

	@Autowired
	private MongoTemplate mongoTemplate;

	@Autowired
	private ApplicationContext applicationContext;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private MongoCollectionInitializer mongoCollectionInitializer;

	@Test
	void contextLoads() {
	}

	@Test
	void repositoriesUseTheirOwnDatabase() {
		assertEquals(Set.of("userRepository", "srsProgressRepository"),
				Set.copyOf(Arrays.asList(applicationContext.getBeanNamesForType(JpaRepository.class))));
		assertEquals(Set.of("vocabularyRepository", "grammarRepository", "conjugationRepository",
				"topicRepository", "userVocabularyRepository", "reviewLogRepository"),
				Set.copyOf(Arrays.asList(applicationContext.getBeanNamesForType(MongoRepository.class))));
		assertEquals(Set.of(User.class, SrsProgress.class), entityManagerFactory.getMetamodel().getEntities()
				.stream().map(EntityType::getJavaType).collect(Collectors.toSet()));
	}

	@Test
	void postgresConnectionWorks() throws Exception {
		try (Connection connection = dataSource.getConnection()) {
			connection.setReadOnly(true);
			try (Statement statement = connection.createStatement()) {
				statement.setQueryTimeout(10);
				try (ResultSet result = statement.executeQuery("SELECT 1")) {
					assertTrue(result.next());
					assertEquals(1, result.getInt(1));
				}
			}
		}
	}

	@Test
	void mongoConnectionWorks() {
		Document result = mongoTemplate.executeCommand(new Document("ping", 1));
		assertEquals(1.0, ((Number) result.get("ok")).doubleValue());
	}

	@Test
	void mongoCollectionsExistAndInitializationCanRunAgain() {
		Map<Class<?>, String> collections = Map.of(
				Vocabulary.class, "vocabularies",
				Grammar.class, "grammar_rules",
				Topic.class, "topics",
				UserVocabulary.class, "user_vocabulary",
				ReviewLog.class, "review_logs");
		Set<String> existingCollections = mongoTemplate.getCollectionNames();
		collections.forEach((documentType, collectionName) -> {
			assertEquals(collectionName, mongoTemplate.getCollectionName(documentType));
			assertTrue(existingCollections.contains(collectionName), "Missing collection: " + collectionName);
		});
		mongoCollectionInitializer.run(new DefaultApplicationArguments(new String[0]));
		assertEquals(existingCollections, mongoTemplate.getCollectionNames());
		System.out.println("VERIFIED_MONGO_DATABASE=" + mongoTemplate.getDb().getName());
		System.out.println("VERIFIED_MONGO_COLLECTIONS=" + String.join(",", existingCollections.stream().sorted().toList()));
	}

}
