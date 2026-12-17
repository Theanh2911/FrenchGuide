package FrenchGuide;

import java.io.IOException;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import FrenchGuide.service.VocabularyBatchRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VocabularyBatchRunnerTests {

	@TempDir
	Path directory;

	private static final URI API = URI.create("http://localhost:8080/api/vocabularies");
	private final JsonMapper mapper = JsonMapper.builder().build();

	@Test
	void countsUniqueWordsAndStopsAtTheExactTarget() throws Exception {
		FakeClient client = new FakeClient();
		client.batches.add(List.of(document("1", "école"), document("2", "e\u0301cole"), document("3", "maison")));
		client.batches.add(List.of(document("4", "MAISON"), document("5", "aller")));
		assertEquals(3, runner(client).run(3, 2, 0));
		assertEquals(3, client.stored.size());
		assertEquals(2, client.generations);
		assertEquals(3, Files.readAllLines(directory.resolve("completed.jsonl")).size());
		assertTrue(client.excluded.get(1).contains("école"));
		assertTrue(mapper.readTree(Files.readString(directory.resolve("checkpoint.json"))).path("pending").isEmpty());
	}

	@Test
	void resumesPendingJsonWithoutCallingGoogleAgainAfterAnUncertainSave() throws Exception {
		FakeClient client = new FakeClient();
		client.batches.add(List.of(document("1", "maison"), document("2", "aller")));
		client.failAfterSavingId = "2";
		assertThrows(IOException.class, () -> runner(client).run(2, 2, 0));
		assertEquals(2, client.stored.size());
		assertEquals(1, Files.readAllLines(directory.resolve("completed.jsonl")).size());
		client.failAfterSavingId = null;
		assertEquals(2, runner(client).run(2, 2, 0));
		assertEquals(1, client.generations);
		assertEquals(3, client.saves);
		assertEquals(2, Files.readAllLines(directory.resolve("completed.jsonl")).size());
		assertEquals(2, runner(client).run(2, 2, 0));
		assertEquals(3, client.saves);
	}

	@Test
	void missingBackendOrJwtStopsBeforeGeneration() throws Exception {
		FakeClient client = new FakeClient();
		client.failPreflight = true;
		assertThrows(IOException.class, () -> runner(client).run(10, 5, 0));
		assertEquals(0, client.generations);
		assertEquals(0, client.saves);
		assertFalse(Files.exists(directory.resolve("completed.jsonl")));
	}

	@Test
	void repeatedDuplicatesStopWithoutClaimingCompletion() throws Exception {
		FakeClient client = new FakeClient();
		client.batches.add(List.of(document("1", "maison")));
		for (int index = 0; index < 10; index++) client.batches.add(List.of(document("duplicate_" + index, "maison")));
		assertThrows(IOException.class, () -> runner(client).run(2, 1, 0));
		assertEquals(1, client.stored.size());
		assertEquals(1, Files.readAllLines(directory.resolve("completed.jsonl")).size());
	}

	@Test
	void checkpointCannotBeUsedWithAnotherApi() throws Exception {
		FakeClient client = new FakeClient();
		client.batches.add(List.of(document("1", "maison")));
		runner(client).run(1, 1, 0);
		VocabularyBatchRunner other = new VocabularyBatchRunner(client, URI.create("http://localhost:9999/api/vocabularies"), "token", directory);
		assertThrows(IOException.class, () -> other.run(2, 1, 0));
		assertEquals(1, client.stored.size());
	}

	@Test
	void emptyCheckpointCanSwitchFromHttpToLocalMongo() throws Exception {
		Files.writeString(directory.resolve("checkpoint.json"), mapper.writeValueAsString(Map.of(
				"version", 1, "api_url", API.toString(), "next_batch", 0, "pending", List.of())));
		FakeClient client = new FakeClient();
		client.batches.add(List.of(document("1", "maison")));
		URI localMongo = URI.create("mongo-local://test/vocabularies");
		assertEquals(1, new VocabularyBatchRunner(client, localMongo, "", directory).run(1, 1, 0));
		assertEquals(localMongo.toString(), mapper.readTree(Files.readString(directory.resolve("checkpoint.json"))).path("api_url").asText());
	}

	@Test
	void refusesCountsAboveTheAuthorizedTenThousandAndConcurrentRuns() throws Exception {
		FakeClient client = new FakeClient();
		assertThrows(IllegalArgumentException.class, () -> runner(client).run(10001, 5, 0));
		assertThrows(IllegalArgumentException.class, () -> runner(client).run(1, 6, 0));
		try (FileChannel channel = FileChannel.open(directory.resolve("run.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
				var lock = channel.lock()) {
			assertThrows(IOException.class, () -> runner(client).run(1, 1, 0));
		}
		assertEquals(0, client.generations);
	}

	private VocabularyBatchRunner runner(FakeClient client) {
		return new VocabularyBatchRunner(client, API, "test-jwt", directory);
	}

	private String document(String id, String word) {
		return mapper.writeValueAsString(Map.of("_id", id, "word", word));
	}

	private final class FakeClient implements VocabularyBatchRunner.Client {
		final Deque<List<String>> batches = new ArrayDeque<>();
		final Map<String, String> stored = new LinkedHashMap<>();
		final List<Set<String>> excluded = new ArrayList<>();
		int generations;
		int saves;
		boolean failPreflight;
		String failAfterSavingId;

		@Override
		public void checkApiAccess(URI api, String token) throws IOException {
			if (failPreflight) throw new IOException("Unauthorized or backend unavailable");
		}

		@Override
		public List<String> generateBatch(int count, Set<String> excludedWords, int sequence) {
			assertTrue(count >= 1 && count <= 5);
			generations++;
			excluded.add(Set.copyOf(excludedWords));
			return batches.isEmpty() ? List.of() : batches.removeFirst();
		}

		@Override
		public String saveJson(String json, URI api, String token, boolean recoverExisting) throws IOException {
			assertTrue(recoverExisting);
			saves++;
			String id = mapper.readTree(json).path("_id").asText();
			stored.putIfAbsent(id, json);
			if (id.equals(failAfterSavingId)) throw new IOException("Connection lost after server saved the document");
			return stored.get(id);
		}
	}
}
