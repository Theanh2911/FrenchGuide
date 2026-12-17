package FrenchGuide.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import FrenchGuide.entity.mongo.Vocabulary;
import FrenchGuide.exception.InvalidVocabularyException;
import FrenchGuide.exception.VocabularyNotFoundException;
import FrenchGuide.repository.mongo.VocabularyRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndReplaceOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

@Service
public class VocabularyService {

	private final VocabularyRepository vocabularyRepository;

	private final MongoTemplate mongoTemplate;

	public VocabularyService(VocabularyRepository vocabularyRepository, MongoTemplate mongoTemplate) {
		this.vocabularyRepository = vocabularyRepository;
		this.mongoTemplate = mongoTemplate;
	}

	public Vocabulary create(Vocabulary vocabulary) {
		validate(vocabulary);
		if (vocabulary.getId() == null) {
			vocabulary.setId(UUID.randomUUID().toString());
		}
		Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		vocabulary.setCreatedAt(now);
		vocabulary.setUpdatedAt(now);
		return vocabularyRepository.insert(vocabulary);
	}

	public Page<Vocabulary> search(String q, String topic, String cefrLevel, String partOfSpeech, boolean active,
			int page, int size) {
		List<Criteria> filters = new ArrayList<>();
		filters.add(Criteria.where("active").is(active));
		if (q != null && !q.isBlank()) {
			filters.add(Criteria.where("normalizedWord")
					.regex("^" + Pattern.quote(q.trim().toLowerCase(Locale.ROOT))));
		}
		if (topic != null && !topic.isBlank()) {
			filters.add(Criteria.where("topics").is(topic.trim()));
		}
		if (cefrLevel != null) {
			filters.add(Criteria.where("cefrLevel").is(cefrLevel));
		}
		if (partOfSpeech != null) {
			filters.add(Criteria.where("partOfSpeech").is(partOfSpeech));
		}
		Query query = Query.query(new Criteria().andOperator(filters));
		long total = mongoTemplate.count(query, Vocabulary.class);
		PageRequest pageable = PageRequest.of(page, size, Sort.by("normalizedWord", "id"));
		List<Vocabulary> content = mongoTemplate.find(query.with(pageable), Vocabulary.class);
		return new PageImpl<>(content, pageable, total);
	}

	public Vocabulary findById(String id) {
		return vocabularyRepository.findById(id).orElseThrow(() -> new VocabularyNotFoundException(id));
	}

	public Vocabulary update(String id, Vocabulary vocabulary) {
		if (vocabulary.getId() != null && !id.equals(vocabulary.getId())) {
			throw new InvalidVocabularyException("Body _id must match the path ID");
		}
		validate(vocabulary);
		Vocabulary existing = findById(id);
		// MongoDB retains the existing _id when replacing a document without an ID.
		vocabulary.setId(null);
		vocabulary.setCreatedAt(existing.getCreatedAt());
		vocabulary.setUpdatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
		Vocabulary updated = mongoTemplate.findAndReplace(Query.query(Criteria.where("_id").is(id)),
				vocabulary, FindAndReplaceOptions.options().returnNew());
		if (updated == null) {
			throw new VocabularyNotFoundException(id);
		}
		return updated;
	}

	/** Xóa mềm: đặt is_active=false. hard=true mới xóa hẳn khỏi database. */
	public void delete(String id, boolean hard) {
		Query query = Query.query(Criteria.where("_id").is(id));
		boolean found;
		if (hard) {
			found = mongoTemplate.findAndRemove(query, Vocabulary.class) != null;
		}
		else {
			found = mongoTemplate.updateFirst(query, new Update().set("active", false)
					.set("updatedAt", Instant.now().truncatedTo(ChronoUnit.MILLIS)), Vocabulary.class)
					.getMatchedCount() > 0;
		}
		if (!found) {
			throw new VocabularyNotFoundException(id);
		}
	}

	public static void validate(Vocabulary v) {
		boolean verb = "VERB".equals(v.getPartOfSpeech());
		if (verb && v.getVerbDetails() == null) {
			throw new InvalidVocabularyException("verb_details is required when part_of_speech is VERB");
		}
		if (!verb && v.getVerbDetails() != null) {
			throw new InvalidVocabularyException("verb_details is only allowed when part_of_speech is VERB");
		}
		if (verb) {
			validateConjugations(v.getVerbDetails().getConjugations());
		}
		if ("NOUN".equals(v.getPartOfSpeech()) && v.getGenre() == null) {
			throw new InvalidVocabularyException("genre is required when part_of_speech is NOUN");
		}
	}

	private static final List<String> PERSONS = List.of("je", "tu", "il", "nous", "vous", "ils");

	private static final List<String> IMPERATIVE_PERSONS = List.of("tu", "nous", "vous");

	private static final Map<String, Set<String>> TENSES = Map.of(
			"indicatif", Set.of("present", "passe_compose", "imparfait", "plus_que_parfait", "passe_simple",
					"passe_anterieur", "futur_simple", "futur_anterieur"),
			"subjonctif", Set.of("present", "passe", "imparfait", "plus_que_parfait"),
			"conditionnel", Set.of("present", "passe"),
			"imperatif", Set.of("present", "passe"));

	/** Bắt buộc đủ 14 thì (indicatif 8, subjonctif 4, conditionnel 2) x 6 ngôi; imperatif tùy chọn (tu, nous, vous). */
	private static void validateConjugations(Map<String, Map<String, Map<String, String>>> conjugations) {
		conjugations.forEach((mood, tenses) -> {
			Set<String> allowed = TENSES.get(mood);
			if (allowed == null) {
				throw new InvalidVocabularyException("Unknown conjugation mood: " + mood);
			}
			tenses.forEach((tense, forms) -> {
				if (!allowed.contains(tense)) {
					throw new InvalidVocabularyException("Unknown tense " + tense + " for mood " + mood);
				}
				List<String> persons = "imperatif".equals(mood) ? IMPERATIVE_PERSONS : PERSONS;
				if (!forms.keySet().equals(Set.copyOf(persons))) {
					throw new InvalidVocabularyException(
							"Conjugation " + mood + "." + tense + " must contain exactly the persons " + persons);
				}
			});
		});
		TENSES.forEach((mood, allowed) -> {
			if ("imperatif".equals(mood)) {
				return;
			}
			Set<String> present = conjugations.getOrDefault(mood, Map.of()).keySet();
			if (!present.containsAll(allowed)) {
				Set<String> missing = new java.util.TreeSet<>(allowed);
				missing.removeAll(present);
				throw new InvalidVocabularyException("Missing conjugation tenses for " + mood + ": " + missing);
			}
		});
	}
}
