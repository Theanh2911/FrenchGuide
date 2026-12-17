package FrenchGuide.controller;

import java.net.URI;
import java.util.List;

import FrenchGuide.entity.mongo.Vocabulary;
import FrenchGuide.service.VocabularyService;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vocabularies")
public class VocabularyController {

	private final VocabularyService vocabularyService;

	public VocabularyController(VocabularyService vocabularyService) {
		this.vocabularyService = vocabularyService;
	}

	@PostMapping
	public ResponseEntity<Vocabulary> create(@Valid @RequestBody Vocabulary vocabulary) {
		Vocabulary created = vocabularyService.create(vocabulary);
		return ResponseEntity.created(URI.create("/api/vocabularies/" + created.getId())).body(created);
	}

	@GetMapping
	public VocabularyPage findAll(
			@RequestParam(required = false) @Size(max = 100) String q,
			@RequestParam(required = false) @Size(max = 100) String topic,
			@RequestParam(name = "cefr_level", required = false) @Pattern(regexp = "A1|A2|B1|B2|C1|C2") String cefrLevel,
			@RequestParam(name = "part_of_speech", required = false) @Pattern(regexp = "[A-Z]{1,20}") String partOfSpeech,
			@RequestParam(defaultValue = "true") boolean active,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		Page<Vocabulary> result = vocabularyService.search(q, topic, cefrLevel, partOfSpeech, active, page, size);
		return new VocabularyPage(result.getContent(), result.getNumber(), result.getSize(),
				result.getTotalElements(), result.getTotalPages());
	}

	@GetMapping("/{id}")
	public Vocabulary findById(@PathVariable String id) {
		return vocabularyService.findById(id);
	}

	@PutMapping("/{id}")
	public Vocabulary update(@PathVariable String id, @Valid @RequestBody Vocabulary vocabulary) {
		return vocabularyService.update(id, vocabulary);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable String id,
			@RequestParam(defaultValue = "false") boolean hard) {
		vocabularyService.delete(id, hard);
		return ResponseEntity.noContent().build();
	}

	public record VocabularyPage(List<Vocabulary> content, int page, int size,
			@JsonProperty("total_elements") long totalElements,
			@JsonProperty("total_pages") int totalPages) {
	}
}
