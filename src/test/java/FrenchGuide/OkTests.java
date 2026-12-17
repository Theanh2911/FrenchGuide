package FrenchGuide;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OkTests {

	private final JsonMapper mapper = JsonMapper.builder().build();
	private final AtomicReference<JsonNode> requestBody = new AtomicReference<>();
	private final AtomicReference<String> requestKey = new AtomicReference<>();
	private final AtomicReference<String> responseBody = new AtomicReference<>();
	private final AtomicInteger responseStatus = new AtomicInteger(200);
	private final AtomicInteger googleCalls = new AtomicInteger();
	private final AtomicInteger temporaryFailures = new AtomicInteger();
	private final AtomicInteger saveCount = new AtomicInteger();
	private final AtomicInteger saveStatus = new AtomicInteger(201);
	private final AtomicReference<JsonNode> savedBody = new AtomicReference<>();
	private final AtomicReference<String> saveAuthorization = new AtomicReference<>();
	private final AtomicReference<JsonNode> existingDocument = new AtomicReference<>();
	private HttpServer server;
	private URI endpoint;

	@BeforeEach
	void startFakeGoogleServer() throws Exception {
		responseBody.set(envelope(sample().toString(), "STOP"));
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/generate", exchange -> {
			googleCalls.incrementAndGet();
			requestKey.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
			requestBody.set(mapper.readTree(exchange.getRequestBody()));
			byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(temporaryFailures.getAndUpdate(value -> Math.max(0, value - 1)) > 0 ? 503 : responseStatus.get(), bytes.length);
			try (var output = exchange.getResponseBody()) {
				output.write(bytes);
			}
		});
		server.createContext("/vocabularies", exchange -> {
			if ("GET".equals(exchange.getRequestMethod())) {
				String body = exchange.getRequestURI().getPath().equals("/vocabularies")
						? "{\"content\":[]}" : existingDocument.get().toString();
				byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, bytes.length);
				try (var output = exchange.getResponseBody()) { output.write(bytes); }
				return;
			}
			saveCount.incrementAndGet();
			saveAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
			savedBody.set(mapper.readTree(exchange.getRequestBody()));
			byte[] bytes = savedBody.get().toString().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(saveStatus.get(), bytes.length);
			try (var output = exchange.getResponseBody()) {
				output.write(bytes);
			}
		});
		server.start();
		endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/generate");
	}

	@AfterEach
	void stopFakeGoogleServer() {
		server.stop(0);
	}

	@Test
	void sendsSchemaAndReturnsVocabularyWithoutLosingNestedFields() throws Exception {
		try (ok generator = new ok("test-key", endpoint)) {
			assertEquals(sample(), mapper.readTree(generator.generateJson("aller", "masculin")));
		}
		assertEquals("test-key", requestKey.get());
		JsonNode config = requestBody.get().path("generationConfig");
		assertEquals("LOW", config.at("/thinkingConfig/thinkingLevel").asText());
		assertEquals("APPLICATION_JSON", config.at("/responseFormat/text/mimeType").asText());
		JsonNode schema = config.at("/responseFormat/text/schema");
		assertEquals("masculin", schema.at("/properties/genre/enum/0").asText());
		assertEquals("féminin", schema.at("/properties/genre/enum/1").asText());
		assertTrue(schema.path("properties").has("verb_details"));
		JsonNode userInput = mapper.readTree(requestBody.get().at("/contents/0/parts/0/text").asText());
		assertEquals("aller", userInput.path("word").asText());
		assertFalse(requestBody.get().toString().contains("test-key"));
	}

	@Test
	void ignoresThoughtPartsAndCombinesTextParts() throws Exception {
		String json = sample().toString();
		responseBody.set(mapper.writeValueAsString(Map.of("candidates", List.of(Map.of(
				"finishReason", "STOP", "content", Map.of("parts", List.of(
						Map.of("thought", true, "text", "internal reasoning is not JSON"),
						Map.of("text", json.substring(0, 50)), Map.of("text", json.substring(50)))))))));
		try (ok generator = new ok("test-key", endpoint)) {
			assertEquals(sample(), mapper.readTree(generator.generateJson("aller", "masculin")));
		}
	}

	@Test
	void rejectsBadInputBeforeSendingAnHttpRequest() throws Exception {
		try (ok generator = new ok("test-key", endpoint)) {
			assertThrows(IllegalArgumentException.class, () -> generator.generateJson(" ", "masculin"));
			assertThrows(IllegalArgumentException.class, () -> generator.generateJson("aller", null));
			assertThrows(IllegalArgumentException.class, () -> generator.generateJson("aller", "feminin"));
		}
		assertNull(requestBody.get());
	}

	@Test
	void errorResponseDoesNotExposeKeysOrRawGoogleError() throws Exception {
		responseStatus.set(429);
		responseBody.set("{\"error\":{\"message\":\"secret-sentinel\"}}");
		try (ok generator = new ok("secret-sentinel", endpoint)) {
			IOException error = assertThrows(IOException.class, () -> generator.generateJson("aller", "masculin"));
			assertTrue(error.getMessage().contains("429"));
			assertFalse(error.getMessage().contains("secret-sentinel"));
		}
	}

	@Test
	void badRequestShowsTheSchemaErrorWithCredentialsRedacted() throws Exception {
		responseStatus.set(400);
		responseBody.set(mapper.writeValueAsString(Map.of("error", Map.of("status", "INVALID_ARGUMENT",
				"message", "Invalid schema at generationConfig.responseFormat; API key=secret-sentinel"))));
		try (ok generator = new ok("secret-sentinel", endpoint)) {
			IOException error = assertThrows(IOException.class, () -> generator.generateJson("aller", "masculin"));
			assertTrue(error.getMessage().contains("INVALID_ARGUMENT"));
			assertTrue(error.getMessage().contains("Invalid schema"));
			assertFalse(error.getMessage().contains("secret-sentinel"));
		}
		assertEquals(1, googleCalls.get());
	}

	@Test
	void temporaryOverloadIsRetriedButRetryCountIsBounded() throws Exception {
		temporaryFailures.set(2);
		try (ok generator = new ok("test-key", endpoint)) {
			assertEquals(sample(), mapper.readTree(generator.generateJson("aller", "masculin")));
			assertEquals(3, googleCalls.get());
			temporaryFailures.set(10);
			assertThrows(IOException.class, () -> generator.generateJson("aller", "masculin"));
			assertEquals(6, googleCalls.get());
		}
	}

	@Test
	void rejectsIncompleteOrBlockedResponses() throws Exception {
		try (ok generator = new ok("test-key", endpoint)) {
			responseBody.set(envelope(sample().toString(), "MAX_TOKENS"));
			assertThrows(IOException.class, () -> generator.generateJson("aller", "masculin"));
			responseBody.set("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
			assertThrows(IOException.class, () -> generator.generateJson("aller", "masculin"));
		}
	}

	@Test
	void rejectsMalformedJsonMissingFieldsAndInvalidVocabulary() throws Exception {
		ObjectNode missingGenre = sample();
		missingGenre.remove("genre");
		ObjectNode invalidMeaning = sample();
		((ObjectNode) invalidMeaning.at("/meanings/0")).put("meaning_vi", " ");
		ObjectNode invalidId = sample();
		invalidId.putNull("_id");
		try (ok generator = new ok("test-key", endpoint)) {
			for (String text : List.of("```json\n{}\n```", "{} {}", missingGenre.toString(),
					invalidMeaning.toString(), invalidId.toString(), sample().put("unexpected", "x").toString())) {
				responseBody.set(envelope(text, "STOP"));
				assertThrows(IOException.class, () -> generator.generateJson("aller", "masculin"));
			}
		}
	}

	@Test
	void rejectsAResponseForTheWrongGenreOrWord() throws Exception {
		try (ok generator = new ok("test-key", endpoint)) {
			assertThrows(IOException.class, () -> generator.generateJson("aller", "féminin"));
			assertThrows(IOException.class, () -> generator.generateJson("maison", "masculin"));
		}
	}

	@Test
	void validatedJsonIsPostedAsTheCrudRequestBody() throws Exception {
		try (ok generator = new ok("google-key", endpoint)) {
			assertEquals(sample(), mapper.readTree(generator.generateAndSave(
					"aller", "masculin", endpoint.resolve("/vocabularies"), "api-jwt")));
		}
		assertEquals(1, saveCount.get());
		assertEquals(sample(), savedBody.get());
		assertEquals("Bearer api-jwt", saveAuthorization.get());
		assertEquals("google-key", requestKey.get());
	}

	@Test
	void invalidGoogleOutputIsNeverSentToCrudApi() throws Exception {
		responseBody.set(envelope(sample().put("genre", "neutre").toString(), "STOP"));
		try (ok generator = new ok("test-key", endpoint)) {
			assertThrows(IOException.class, () -> generator.generateAndSave(
					"aller", "masculin", endpoint.resolve("/vocabularies"), "api-jwt"));
		}
		assertEquals(0, saveCount.get());
	}

	@Test
	void missingJwtStopsBeforeCallingGoogle() throws Exception {
		try (ok generator = new ok("test-key", endpoint)) {
			assertThrows(IllegalArgumentException.class, () -> generator.generateAndSave(
					"aller", "masculin", endpoint.resolve("/vocabularies"), ""));
		}
		assertNull(requestBody.get());
		assertEquals(0, saveCount.get());
	}

	@Test
	void failedSaveIsNotRetriedOrReportedAsSuccess() throws Exception {
		try (ok generator = new ok("test-key", endpoint)) {
			for (int code : List.of(401, 409, 500)) {
				saveStatus.set(code);
				IOException error = assertThrows(IOException.class, () -> generator.generateAndSave(
						"aller", "masculin", endpoint.resolve("/vocabularies"), "Bearer api-jwt"));
				assertTrue(error.getMessage().contains(Integer.toString(code)));
			}
		}
		assertEquals(3, saveCount.get());
		assertEquals("Bearer api-jwt", saveAuthorization.get());
	}

	@Test
	void batchUsesAWrapperSchemaAndFiltersInvalidOrDuplicateWords() throws Exception {
		ObjectNode invalid = sample().put("genre", "neutre");
		ObjectNode duplicate = sample().put("_id", "fr_duplicate").put("word", "ALLER");
		responseBody.set(envelope(mapper.writeValueAsString(Map.of("vocabularies", List.of(sample(), invalid, duplicate))), "STOP"));
		try (ok generator = new ok("test-key", endpoint)) {
			List<String> generated = generator.generateBatch(3, Set.of("maison"), 5);
			assertEquals(1, generated.size());
			assertEquals(sample(), mapper.readTree(generated.get(0)));
		}
		JsonNode batchSchema = requestBody.get().at("/generationConfig/responseFormat/text/schema");
		assertFalse(batchSchema.has("$defs"));
		assertFalse(batchSchema.at("/properties/vocabularies/items").has("$defs"));
		assertFalse(batchSchema.at("/properties/vocabularies").has("maxItems"));
		assertFalse(batchSchema.toString().contains("\"$ref\""));
		assertTrue(batchSchema.at("/properties/vocabularies/items/properties/verb_details/properties/conjugations/properties/indicatif/properties/present/properties").has("je"));
		assertEquals(3, mapper.readTree(requestBody.get().at("/contents/0/parts/0/text").asText()).path("count").asInt());
		assertFalse(requestBody.get().at("/systemInstruction/parts/0/text").asText().contains("Create 10000"));
	}

	@Test
	void batchRejectsOversizedResponsesAndSkipsAlreadyCompletedWords() throws Exception {
		responseBody.set(envelope(mapper.writeValueAsString(Map.of("vocabularies", List.of(sample(), sample()))), "STOP"));
		try (ok generator = new ok("test-key", endpoint)) {
			assertThrows(IOException.class, () -> generator.generateBatch(1, Set.of(), 0));
			responseBody.set(envelope(mapper.writeValueAsString(Map.of("vocabularies", List.of(sample()))), "STOP"));
			assertTrue(generator.generateBatch(1, Set.of("aller"), 1).isEmpty());
		}
	}

	@Test
	void preflightChecksBackendWithoutCallingGoogle() throws Exception {
		try (ok generator = new ok("test-key", endpoint)) {
			generator.checkApiAccess(endpoint.resolve("/vocabularies"), "api-jwt");
		}
		assertNull(requestBody.get());
		assertEquals(0, saveCount.get());
	}

	@Test
	void resumeCanVerifyAnExistingDocumentAfterAnUncertainSave() throws Exception {
		saveStatus.set(409);
		existingDocument.set(sample());
		try (ok generator = new ok("test-key", endpoint)) {
			assertEquals(sample(), mapper.readTree(generator.saveJson(sample().toString(),
					endpoint.resolve("/vocabularies"), "api-jwt", true)));
			existingDocument.set(sample().put("word", "different-word"));
			assertThrows(IOException.class, () -> generator.saveJson(sample().toString(),
					endpoint.resolve("/vocabularies"), "api-jwt", true));
		}
	}

	private ObjectNode sample() throws Exception {
		try (InputStream input = getClass().getResourceAsStream("/fixtures/vocabulary-aller.json")) {
			return (ObjectNode) mapper.readTree(input);
		}
	}

	private String envelope(String text, String finishReason) {
		return mapper.writeValueAsString(Map.of("candidates", List.of(Map.of(
				"finishReason", finishReason, "content", Map.of("parts", List.of(Map.of("text", text)))))));
	}
}
