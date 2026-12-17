package FrenchGuide.entity.mongo;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Document(collection = "review_logs")
@Getter
@Setter
@NoArgsConstructor
public class ReviewLog {

	@Id
	private String id;
}
