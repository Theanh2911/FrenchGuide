package FrenchGuide;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import FrenchGuide.entity.mongo.Vocabulary;
import FrenchGuide.repository.mongo.VocabularyRepository;
import FrenchGuide.service.VocabularyBatchRunner;
import FrenchGuide.service.VocabularyService;
import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.MongoException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import org.bson.Document;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import tools.jackson.databind.json.JsonMapper;

/** Trusted local import path, separate from HTTP API authentication. */
public final class LocalMongoVocabularyClient implements VocabularyBatchRunner.Client, AutoCloseable {

	private final ok generator;
	private final MongoTemplate template;
	private final VocabularyService service;
	private final URI destination;
	private final MongoClient ownedClient;
	private final JsonMapper mapper = JsonMapper.builder().build();

	LocalMongoVocabularyClient(ok generator, MongoTemplate template, VocabularyService service, URI destination) {
		this(generator, template, service, destination, null);
	}

	private LocalMongoVocabularyClient(ok generator, MongoTemplate template, VocabularyService service,
			URI destination, MongoClient ownedClient) {
		this.generator = generator;
		this.template = template;
		this.service = service;
		this.destination = destination;
		this.ownedClient = ownedClient;
	}

	public static LocalMongoVocabularyClient open(ok generator, Properties local, Path yamlPath) throws IOException {
		StandardEnvironment environment = new StandardEnvironment();
		environment.getPropertySources().addLast(new PropertiesPropertySource("local-env", local));
		if (Files.isRegularFile(yamlPath)) {
			YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
			yaml.setResources(new FileSystemResource(yamlPath));
			Properties properties = yaml.getObject();
			if (properties != null) environment.getPropertySources().addLast(new PropertiesPropertySource("local-mongo", properties));
		}
		String uri;
		String database;
		try {
			uri = environment.getProperty("MONGODB_URI", environment.getProperty("spring.mongodb.uri"));
			if (uri == null || uri.isBlank()) throw new IllegalArgumentException();
			uri = unquote(environment.resolveRequiredPlaceholders(uri));
			ConnectionString connection = new ConnectionString(uri);
			database = environment.getProperty("MONGODB_DATABASE", environment.getProperty("spring.mongodb.database", connection.getDatabase()));
			if (database == null || database.isBlank()) throw new IllegalArgumentException();
			database = unquote(environment.resolveRequiredPlaceholders(database));
			MongoClientSettings settings = MongoClientSettings.builder().applyConnectionString(connection)
					.applyToClusterSettings(cluster -> cluster.serverSelectionTimeout(15, TimeUnit.SECONDS)).build();
			MongoClient client = MongoClients.create(settings);
			try {
				MongoTemplate template = new MongoTemplate(client, database);
				VocabularyRepository repository = new MongoRepositoryFactory(template).getRepository(VocabularyRepository.class);
				String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
						.digest((connection.getHosts().toString() + "/" + database).getBytes(StandardCharsets.UTF_8)));
				URI destination = URI.create("mongo-local://" + hash.substring(0, 24) + "/vocabularies");
				return new LocalMongoVocabularyClient(generator, template,
						new VocabularyService(repository, template), destination, client);
			}
			catch (RuntimeException | NoSuchAlgorithmException exception) {
				client.close();
				throw exception;
			}
		}
		catch (RuntimeException | NoSuchAlgorithmException exception) {
			throw new IOException("Cannot initialize MongoDB. Check MONGODB_URI/MONGODB_DATABASE or application-local.yml; credentials were not logged.");
		}
	}

	public URI destination() {
		return destination;
	}

	@Override
	public void checkApiAccess(URI ignored, String ignoredToken) throws IOException {
		try {
			template.executeCommand(new Document("ping", 1));
		}
		catch (MongoException | DataAccessException exception) {
			throw new IOException("MongoDB connection failed; check the local database configuration before generating.");
		}
	}

	@Override
	public List<String> generateBatch(int count, Set<String> excludedWords, int sequence) throws IOException, InterruptedException {
		return generator.generateBatch(count, excludedWords, sequence);
	}

	@Override
	public String saveJson(String json, URI ignored, String ignoredToken, boolean recoverExisting) throws IOException {
		Vocabulary vocabulary = generator.parseValidatedVocabulary(json);
		try {
			return mapper.writeValueAsString(service.create(vocabulary));
		}
		catch (DuplicateKeyException duplicate) {
			if (recoverExisting) {
				try {
					Vocabulary existing = service.findById(vocabulary.getId());
				if (VocabularyBatchRunner.wordKey(existing.getWord()).equals(VocabularyBatchRunner.wordKey(vocabulary.getWord()))
						&& existing.getPartOfSpeech().equals(vocabulary.getPartOfSpeech())
						&& java.util.Objects.equals(existing.getGenre(), vocabulary.getGenre())) return mapper.writeValueAsString(existing);
				}
				catch (FrenchGuide.exception.VocabularyNotFoundException notFound) {
					// Trùng word + part_of_speech với một _id khác.
				}
			}
			throw new IOException("Vocabulary _id or word/part_of_speech already exists in MongoDB; the existing document was not overwritten.");
		}
		catch (MongoException | DataAccessException exception) {
			throw new IOException("MongoDB save failed; pending JSON is retained for resuming.");
		}
	}

	@Override
	public void close() {
		if (ownedClient != null) ownedClient.close();
	}

	private static String unquote(String value) {
		String result = value.strip();
		if (result.length() >= 2 && ((result.startsWith("\"") && result.endsWith("\""))
				|| (result.startsWith("'") && result.endsWith("'")))) return result.substring(1, result.length() - 1);
		return result;
	}
}
