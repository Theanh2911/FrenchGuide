package FrenchGuide.exception;

public class VocabularyNotFoundException extends RuntimeException {

	public VocabularyNotFoundException(String id) {
		super("Vocabulary not found: " + id);
	}
}
