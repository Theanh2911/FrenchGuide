package FrenchGuide.entity.mongo;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import org.springframework.data.mongodb.core.mapping.MongoId;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Document(collection = "vocabularies")
@Getter
@Setter
@NoArgsConstructor
public class Vocabulary {

	@MongoId(FieldType.STRING)
	@JsonProperty("_id")
	@Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
	private String id;

	@NotBlank
	@Pattern(regexp = "fr", message = "language must be fr")
	private String language;

	@NotBlank
	private String word;

	@NotBlank
	@Field("normalized_word")
	@JsonProperty("normalized_word")
	private String normalizedWord;

	@NotBlank
	@Pattern(regexp = "NOUN|VERB|ADJECTIVE|ADVERB|PRONOUN|PREPOSITION|CONJUNCTION|DETERMINER|INTERJECTION|PHRASE",
			message = "part_of_speech must be one of NOUN, VERB, ADJECTIVE, ADVERB, PRONOUN, PREPOSITION, CONJUNCTION, DETERMINER, INTERJECTION, PHRASE")
	@Field("part_of_speech")
	@JsonProperty("part_of_speech")
	private String partOfSpeech;

	@Pattern(regexp = "masculin|féminin", message = "genre must be masculin or féminin")
	private String genre;

	private String ipa;

	@Valid
	@NotNull
	private List<@NotNull Pronunciation> pronunciations = new ArrayList<>();

	@NotBlank
	@Pattern(regexp = "A1|A2|B1|B2|C1|C2")
	@Field("cefr_level")
	@JsonProperty("cefr_level")
	private String cefrLevel;

	@Positive
	@Field(value = "frequency_rank", write = Field.Write.ALWAYS)
	@JsonProperty("frequency_rank")
	private Integer frequencyRank;

	@NotNull
	private List<@NotBlank String> topics = new ArrayList<>();

	@Valid
	@NotEmpty
	private List<@NotNull Meaning> meanings = new ArrayList<>();

	@Valid
	@Field("verb_details")
	@JsonProperty("verb_details")
	private VerbDetails verbDetails;

	@Valid
	@NotNull
	@Field("grammar_patterns")
	@JsonProperty("grammar_patterns")
	private List<@NotNull GrammarPattern> grammarPatterns = new ArrayList<>();

	@NotNull
	@Field("related_words")
	@JsonProperty("related_words")
	private List<@NotBlank String> relatedWords = new ArrayList<>();

	@NotNull
	private List<@NotBlank String> tags = new ArrayList<>();

	@NotNull
	@Field("is_active")
	@JsonProperty("is_active")
	private Boolean active = true;

	@Field("created_at")
	@JsonProperty(value = "created_at", access = JsonProperty.Access.READ_ONLY)
	private Instant createdAt;

	@Field("updated_at")
	@JsonProperty(value = "updated_at", access = JsonProperty.Access.READ_ONLY)
	private Instant updatedAt;

	@NotNull
	@Min(1)
	@Field("schema_version")
	@JsonProperty("schema_version")
	private Integer schemaVersion = 1;

	@Getter
	@Setter
	@NoArgsConstructor
	public static class Pronunciation {

		@NotBlank
		private String locale;

		@Field(value = "audio_url", write = Field.Write.ALWAYS)
		@JsonProperty("audio_url")
		private String audioUrl;
	}

	@Getter
	@Setter
	@NoArgsConstructor
	public static class Meaning {

		@NotBlank
		@Field("sense_id")
		@JsonProperty("sense_id")
		private String senseId;

		@NotBlank
		@Field("meaning_vi")
		@JsonProperty("meaning_vi")
		private String meaningVi;

		@Field("meaning_en")
		@JsonProperty("meaning_en")
		private String meaningEn;

		@Field("definition_fr")
		@JsonProperty("definition_fr")
		private String definitionFr;

		@Pattern(regexp = "A1|A2|B1|B2|C1|C2")
		@Field("cefr_level")
		@JsonProperty("cefr_level")
		private String cefrLevel;

		@Valid
		@NotNull
		private List<@NotNull Example> examples = new ArrayList<>();

		@NotNull
		private List<@NotBlank String> synonyms = new ArrayList<>();

		@NotNull
		private List<@NotBlank String> antonyms = new ArrayList<>();
	}

	@Getter
	@Setter
	@NoArgsConstructor
	public static class Example {

		@NotBlank
		private String fr;

		private String vi;

		private String en;

		@Field(value = "audio_url", write = Field.Write.ALWAYS)
		@JsonProperty("audio_url")
		private String audioUrl;
	}

	@Getter
	@Setter
	@NoArgsConstructor
	public static class VerbDetails {

		@NotNull
		@Min(1)
		@Max(3)
		private Integer group;

		private String auxiliary;

		@NotNull
		@Field("is_irregular")
		@JsonProperty("is_irregular")
		private Boolean irregular = false;

		@NotNull
		@Field("is_pronominal")
		@JsonProperty("is_pronominal")
		private Boolean pronominal = false;

		@Field("past_participle")
		@JsonProperty("past_participle")
		private String pastParticiple;

		@Field("present_participle")
		@JsonProperty("present_participle")
		private String presentParticiple;

		@NotNull
		private Map<@Pattern(regexp = "[a-z_]+") String,
				@NotNull Map<@Pattern(regexp = "[a-z_]+") String,
						@NotNull Map<@Pattern(regexp = "[a-z_]+") String, @NotBlank String>>> conjugations = new LinkedHashMap<>();
	}

	@Getter
	@Setter
	@NoArgsConstructor
	public static class GrammarPattern {

		@NotBlank
		private String pattern;

		@NotBlank
		@Field("meaning_vi")
		@JsonProperty("meaning_vi")
		private String meaningVi;

		@NotBlank
		private String example;
	}
}
