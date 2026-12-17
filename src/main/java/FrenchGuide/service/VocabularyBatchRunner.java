package FrenchGuide.service;

import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Resumable workflow bounded to the user-requested maximum of 10,000 words. */
public final class VocabularyBatchRunner {

	public interface Client {
		void checkApiAccess(URI api, String token) throws IOException, InterruptedException;
		List<String> generateBatch(int count, Set<String> excludedWords, int sequence) throws IOException, InterruptedException;
		String saveJson(String json, URI api, String token, boolean recoverExisting) throws IOException, InterruptedException;
	}

	private final Client client;
	private final URI api;
	private final String token;
	private final Path directory;
	private final JsonMapper mapper = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

	public VocabularyBatchRunner(Client client, URI api, String token, Path directory) {
		this.client = client;
		this.api = api;
		this.token = token;
		this.directory = directory.toAbsolutePath().normalize();
	}

	public int run(int target, int batchSize, long delayMillis) throws IOException, InterruptedException {
		if (target < 1 || target > 10_000 || batchSize < 1 || batchSize > 5 || delayMillis < 0 || delayMillis > 60_000) {
			throw new IllegalArgumentException("Target: 1..10000; batch size: 1..5; delay: 0..60000 ms");
		}
		Files.createDirectories(directory);
		try (FileChannel channel = FileChannel.open(directory.resolve("run.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
			try (FileLock lock = channel.tryLock()) {
				if (lock == null) throw new IOException("Another batch run is using this state directory");
				return runLocked(target, batchSize, delayMillis);
			}
			catch (OverlappingFileLockException exception) {
				throw new IOException("Another batch run is using this state directory");
			}
		}
	}

	private int runLocked(int target, int batchSize, long delayMillis) throws IOException, InterruptedException {
		Path checkpoint = directory.resolve("checkpoint.json");
		Path receipts = directory.resolve("completed.jsonl");
		Map<String, String> completed = new LinkedHashMap<>();
		Set<String> ids = new HashSet<>();
		List<JsonNode> pending = new ArrayList<>();
		int sequence = 0;
		if (Files.exists(checkpoint)) {
			JsonNode state = read(Files.readString(checkpoint));
			boolean unused = state.path("pending").isArray() && state.path("pending").isEmpty()
					&& (!Files.exists(receipts) || Files.size(receipts) == 0);
			if (state.path("version").asInt() != 1
					|| (!api.toString().equals(state.path("api_url").asText()) && !unused)) {
				throw new IOException("Checkpoint belongs to a different API or format; use a separate state directory");
			}
			sequence = state.path("next_batch").asInt();
			if (!state.path("pending").isArray() || sequence < 0) throw new IOException("Invalid batch checkpoint");
			state.path("pending").forEach(pending::add);
		}
		else if (Files.exists(receipts) && Files.size(receipts) > 0) {
			throw new IOException("Missing checkpoint for existing receipts; refusing to reuse an unknown run");
		}
		if (Files.exists(receipts)) {
			for (String line : Files.readAllLines(receipts, StandardCharsets.UTF_8)) {
				if (line.isBlank()) continue;
				JsonNode receipt = read(line);
				String key = wordKey(receipt.path("word").asText());
				String id = receipt.path("id").asText();
				if (key.isBlank() || id.isBlank()) throw new IOException("Invalid completed receipt");
				if (!completed.containsKey(key) && ids.add(id)) completed.put(key, id);
			}
		}
		pending.removeIf(document -> completed.containsKey(wordKey(document.path("word").asText()))
				|| ids.contains(document.path("_id").asText()));
		writeCheckpoint(checkpoint, sequence, pending);
		System.out.printf("Batch progress: %d/%d confirmed unique words. State: %s%n", completed.size(), target, directory);
		if (completed.size() >= target) return completed.size();
		client.checkApiAccess(api, token);
		int emptyBatches = 0;
		int generationLimit = Math.min(10_000, Math.max(20, ((target + batchSize - 1) / batchSize) * 3));
		while (completed.size() < target) {
			if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Batch interrupted");
			if (pending.isEmpty()) {
				if (sequence >= generationLimit) throw new IOException("Generation request limit reached; progress is saved");
				if (delayMillis > 0 && sequence > 0) Thread.sleep(delayMillis);
				int currentSequence = sequence++;
				writeCheckpoint(checkpoint, sequence, pending);
				List<String> generated = client.generateBatch(Math.min(batchSize, target - completed.size()),
						new LinkedHashSet<>(completed.keySet()), currentSequence);
				Set<String> selectedWords = new HashSet<>(completed.keySet());
				Set<String> selectedIds = new HashSet<>(ids);
				for (String json : generated) {
					JsonNode document = read(json);
					String key = wordKey(document.path("word").asText());
					String id = document.path("_id").asText();
					if (key.isBlank() || id.isBlank()) throw new IOException("Generated document has no word or ID");
					if (selectedWords.add(key) && selectedIds.add(id)) pending.add(document);
					if (pending.size() >= Math.min(batchSize, target - completed.size())) break;
				}
				writeCheckpoint(checkpoint, sequence, pending);
				if (pending.isEmpty()) {
					if (++emptyBatches >= 10) throw new IOException("Stopped after 10 batches without new valid words; progress is saved");
					continue;
				}
			}
			JsonNode document = pending.get(0);
			String savedJson = client.saveJson(mapper.writeValueAsString(document), api, token, true);
			JsonNode saved = read(savedJson);
			String id = document.path("_id").asText();
			String key = wordKey(document.path("word").asText());
			if (!id.equals(saved.path("_id").asText()) || !key.equals(wordKey(saved.path("word").asText()))) {
				throw new IOException("API returned an unexpected saved document; pending state was retained");
			}
			appendReceipt(receipts, id, document.path("word").asText());
			completed.put(key, id);
			ids.add(id);
			pending.remove(0);
			writeCheckpoint(checkpoint, sequence, pending);
			emptyBatches = 0;
			System.out.printf("Saved %d/%d: %s%n", completed.size(), target, id);
		}
		return completed.size();
	}

	private void writeCheckpoint(Path path, int sequence, List<JsonNode> pending) throws IOException {
		String json = mapper.writeValueAsString(Map.of("version", 1, "api_url", api.toString(), "next_batch", sequence, "pending", pending));
		Path temporary = directory.resolve("checkpoint.json.tmp");
		writeDurably(temporary, json + "\n", false);
		try {
			Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		}
		catch (AtomicMoveNotSupportedException exception) {
			Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private void appendReceipt(Path path, String id, String word) throws IOException {
		writeDurably(path, mapper.writeValueAsString(Map.of("id", id, "word", word)) + "\n", true);
	}

	private void writeDurably(Path path, String text, boolean append) throws IOException {
		try (FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
				append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
			ByteBuffer buffer = StandardCharsets.UTF_8.encode(text);
			while (buffer.hasRemaining()) channel.write(buffer);
			channel.force(true);
		}
	}

	private JsonNode read(String json) throws IOException {
		try {
			JsonNode node = mapper.readTree(json);
			if (node == null || !node.isObject()) throw new IOException("Invalid batch state/document");
			return node;
		}
		catch (RuntimeException exception) {
			throw new IOException("Cannot parse batch state/document; original files were preserved");
		}
	}

	public static String wordKey(String word) {
		return Normalizer.normalize(word, Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
	}
}
