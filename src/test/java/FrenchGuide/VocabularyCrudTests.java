package FrenchGuide;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import FrenchGuide.repository.mongo.VocabularyRepository;
import FrenchGuide.service.VocabularyService;
import com.mongodb.client.MongoClient;
import com.sun.net.httpserver.HttpServer;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"spring.jpa.hibernate.ddl-auto=none",
		"spring.sql.init.mode=never",
		"app.security.permit-all=false",
		"app.security.jwt.secret=dGVzdC1vbmx5LXNlY3JldC1rZXktMzItYnl0ZXMtbG9uZy0xMjM0NTY=",
		"app.security.jwt.issuer=vocabulary-test",
		"app.security.jwt.audience=vocabulary-test-api"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class VocabularyCrudTests {

	private static final String TEST_DATABASE = "fgv_t_" + UUID.randomUUID().toString().replace("-", "");
	private static final String ID = "fr_aller_verb_01";
	private static final String BASE_URL = "/api/vocabularies";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private VocabularyRepository vocabularyRepository;

	@Autowired
	private MongoTemplate mongoTemplate;

	@Autowired
	private MongoClient mongoClient;

	private String authorization;

	@LocalServerPort
	private int serverPort;

	@DynamicPropertySource
	static void temporaryMongoDatabase(DynamicPropertyRegistry registry) {
		registry.add("spring.mongodb.database", () -> TEST_DATABASE);
	}

	@BeforeEach
	void setUp() {
		assertEquals(TEST_DATABASE, mongoTemplate.getDb().getName());
		vocabularyRepository.deleteAll();
		JwtClaimsSet claims = JwtClaimsSet.builder().issuer("vocabulary-test").subject("crud-test-user")
				.audience(List.of("vocabulary-test-api")).issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(300)).claim("roles", List.of("ADMIN")).build();
		authorization = "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(
				JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

	@AfterAll
	void removeTemporaryDatabase() {
		assertEquals(TEST_DATABASE, mongoTemplate.getDb().getName());
		assertTrue(TEST_DATABASE.matches("fgv_t_[a-f0-9]{32}"));
		mongoTemplate.getDb().drop();
	}

	@Test
	void completeCrudPreservesTheStandardDocument() throws Exception {
		ObjectNode sample = sample();
		String response = mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(sample.toString()))
				.andExpect(status().isCreated())
				.andExpect(header().string(HttpHeaders.LOCATION, BASE_URL + "/" + ID))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		JsonNode created = objectMapper.readTree(response);
		for (String field : List.of("_id", "language", "word", "normalized_word", "part_of_speech", "genre", "ipa",
				"pronunciations", "cefr_level", "frequency_rank", "topics", "meanings", "verb_details",
				"grammar_patterns", "related_words", "tags", "is_active", "schema_version")) {
			assertEquals(sample.get(field), created.get(field), "Wrong JSON field: " + field);
		}
		String createdAt = created.get("created_at").asText();
		assertNotNull(Instant.parse(createdAt));
		assertNotNull(Instant.parse(created.get("updated_at").asText()));
		assertFalse(created.has("id"));
		assertFalse(created.has("verbDetails"));

		Document stored = mongoTemplate.getCollection("vocabularies").find(new Document("_id", ID)).first();
		assertNotNull(stored);
		assertEquals("aller", stored.getString("normalized_word"));
		assertEquals("masculin", stored.getString("genre"));
		assertInstanceOf(String.class, stored.get("_id"));
		assertInstanceOf(java.util.Date.class, stored.get("created_at"));
		assertTrue(stored.containsKey("frequency_rank"));
		assertEquals("allé", stored.get("verb_details", Document.class).getString("past_participle"));
		assertFalse(stored.containsKey("normalizedWord"));

		mockMvc.perform(get(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$._id").value(ID))
				.andExpect(jsonPath("$.verb_details.conjugations.indicatif.present.je").value("vais"));
		mockMvc.perform(get(BASE_URL).param("page", "0").param("size", "1")
				.header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content[0]._id").value(ID))
				.andExpect(jsonPath("$.total_elements").value(1)).andExpect(jsonPath("$.total_pages").value(1));

		sample.remove("_id");
		sample.put("is_active", false);
		sample.put("word", "aller modifié");
		sample.put("genre", "féminin");
		sample.put("created_at", "1970-01-01T00:00:00Z");
		sample.put("updated_at", "1970-01-01T00:00:00Z");
		mockMvc.perform(put(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(sample.toString()))
				.andExpect(status().isOk()).andExpect(jsonPath("$._id").value(ID))
				.andExpect(jsonPath("$.word").value("aller modifié"))
				.andExpect(jsonPath("$.genre").value("féminin"))
				.andExpect(jsonPath("$.is_active").value(false))
				.andExpect(jsonPath("$.created_at").value(createdAt));
		assertNotEquals(Instant.EPOCH, vocabularyRepository.findById(ID).orElseThrow().getUpdatedAt());
		assertEquals("féminin", vocabularyRepository.findById(ID).orElseThrow().getGenre());
		mockMvc.perform(delete(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isNoContent());
		mockMvc.perform(get(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isNotFound());
		assertEquals(0, vocabularyRepository.count());
	}

	@Test
	void duplicateIdReturnsConflictWithoutOverwritingExistingDocument() throws Exception {
		createSample();
		ObjectNode duplicate = sample().put("word", "should not overwrite");
		mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(duplicate.toString()))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.status").value(409));
		assertEquals("aller", vocabularyRepository.findById(ID).orElseThrow().getWord());
		assertEquals(1, vocabularyRepository.count());
	}

	@Test
	void missingDocumentsReturnNotFound() throws Exception {
		mockMvc.perform(get(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isNotFound());
		mockMvc.perform(put(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(sample().toString()))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isNotFound());
		assertEquals(0, vocabularyRepository.count());
	}

	@Test
	void updateCannotChangeTheDocumentId() throws Exception {
		createSample();
		ObjectNode differentId = sample().put("_id", "different_id");
		mockMvc.perform(put(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(differentId.toString()))
				.andExpect(status().isBadRequest());
		assertTrue(vocabularyRepository.existsById(ID));
		assertFalse(vocabularyRepository.existsById("different_id"));
	}

	@Test
	void nestedValidationRejectsInvalidExamplesAndVerbGroups() throws Exception {
		ObjectNode invalid = sample();
		((ObjectNode) invalid.at("/meanings/0/examples/0")).put("fr", " ");
		((ObjectNode) invalid.get("verb_details")).put("group", 4);
		mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(invalid.toString()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isMap());
		assertEquals(0, vocabularyRepository.count());
	}

	@Test
	void genreIsRequiredAndRestrictedOnCreateAndUpdate() throws Exception {
		createSample();
		ObjectNode missing = sample();
		missing.remove("genre");
		ObjectNode nullGenre = sample();
		nullGenre.putNull("genre");
		List<ObjectNode> invalidDocuments = new java.util.ArrayList<>(List.of(missing, nullGenre));
		for (String invalidGenre : List.of("", " ", "neutre", "Masculin", "feminin")) {
			invalidDocuments.add(sample().put("genre", invalidGenre));
		}
		for (ObjectNode invalid : invalidDocuments) {
			mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
					.contentType(MediaType.APPLICATION_JSON).content(invalid.toString()))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.genre").exists());
			mockMvc.perform(put(BASE_URL + "/" + ID).header(HttpHeaders.AUTHORIZATION, authorization)
					.contentType(MediaType.APPLICATION_JSON).content(invalid.toString()))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.genre").exists());
		}
		assertEquals(1, vocabularyRepository.count());
		assertEquals("masculin", vocabularyRepository.findById(ID).orElseThrow().getGenre());
	}

	@Test
	void invalidPaginationAndMalformedJsonReturnBadRequest() throws Exception {
		for (String[] query : List.of(new String[]{"page", "-1"}, new String[]{"size", "0"}, new String[]{"size", "101"})) {
			mockMvc.perform(get(BASE_URL).param(query[0], query[1]).header(HttpHeaders.AUTHORIZATION, authorization))
					.andExpect(status().isBadRequest());
		}
		mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content("{broken-json"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void apiRequiresAuthentication() throws Exception {
		mockMvc.perform(get(BASE_URL)).andExpect(status().isUnauthorized());
		mockMvc.perform(post(BASE_URL).contentType(MediaType.APPLICATION_JSON).content(sample().toString()))
				.andExpect(status().isUnauthorized());
		assertEquals(0, vocabularyRepository.count());
	}

	@Test
	void createCanGenerateAnIdAndKeepsHexIdsAsStrings() throws Exception {
		ObjectNode generated = sample();
		generated.remove("_id");
		String response = mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(generated.toString()))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		UUID.fromString(objectMapper.readTree(response).get("_id").asText());
		String hexId = "0123456789abcdef01234567";
		mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(sample().put("_id", hexId).toString()))
				.andExpect(status().isCreated());
		assertNotNull(mongoTemplate.getCollection("vocabularies").find(new Document("_id", hexId)).first());
	}

	@Test
	void generatedJsonIsSavedThroughTheRealAuthenticatedApi() throws Exception {
		String envelope = objectMapper.writeValueAsString(java.util.Map.of("candidates", List.of(java.util.Map.of(
				"finishReason", "STOP", "content", java.util.Map.of("parts", List.of(java.util.Map.of("text", sample().toString())))))));
		HttpServer fakeGoogle = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		fakeGoogle.createContext("/generate", exchange -> {
			exchange.getRequestBody().readAllBytes();
			byte[] bytes = envelope.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, bytes.length);
			try (var output = exchange.getResponseBody()) {
				output.write(bytes);
			}
		});
		fakeGoogle.start();
		try (ok generator = new ok("fake-google-key", URI.create("http://127.0.0.1:" + fakeGoogle.getAddress().getPort() + "/generate"))) {
			JsonNode saved = objectMapper.readTree(generator.generateAndSave("aller", "masculin",
					URI.create("http://127.0.0.1:" + serverPort + BASE_URL), authorization));
			assertEquals(ID, saved.path("_id").asText());
			assertNotNull(Instant.parse(saved.path("created_at").asText()));
			assertEquals("masculin", vocabularyRepository.findById(ID).orElseThrow().getGenre());
			assertEquals(1, vocabularyRepository.count());
		}
		finally {
			fakeGoogle.stop(0);
		}
	}

	@Test
	void localImportSavesWithoutJwtWhileHttpApiStillRequiresAuthentication() throws Exception {
		MongoTemplate directTemplate = new MongoTemplate(mongoClient, TEST_DATABASE);
		VocabularyRepository directRepository = new MongoRepositoryFactory(directTemplate).getRepository(VocabularyRepository.class);
		VocabularyService directService = new VocabularyService(directRepository, directTemplate);
		URI destination = URI.create("mongo-local://integration/vocabularies");
		try (ok generator = new ok("unused-test-key", URI.create("http://127.0.0.1:1/generate"));
				LocalMongoVocabularyClient store = new LocalMongoVocabularyClient(generator, directTemplate, directService, destination)) {
			store.checkApiAccess(destination, "");
			JsonNode saved = objectMapper.readTree(store.saveJson(sample().toString(), destination, "", true));
			assertEquals(ID, saved.path("_id").asText());
			assertNotNull(Instant.parse(saved.path("created_at").asText()));
			JsonNode recovered = objectMapper.readTree(store.saveJson(sample().toString(), destination, "", true));
			assertEquals(saved.path("created_at"), recovered.path("created_at"));
			assertEquals(1, directRepository.count());
			assertThrows(java.io.IOException.class, () -> store.saveJson(sample().put("genre", "neutre").toString(), destination, "", true));
			assertThrows(java.io.IOException.class, () -> store.saveJson(sample().put("word", "different-word").toString(), destination, "", true));
			assertEquals("aller", directRepository.findById(ID).orElseThrow().getWord());
		}
		mockMvc.perform(get(BASE_URL)).andExpect(status().isUnauthorized());
	}

	private void createSample() throws Exception {
		mockMvc.perform(post(BASE_URL).header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON).content(sample().toString()))
				.andExpect(status().isCreated());
	}

	private ObjectNode sample() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("/fixtures/vocabulary-aller.json")) {
			assertNotNull(input);
			return (ObjectNode) objectMapper.readTree(input);
		}
	}
}
