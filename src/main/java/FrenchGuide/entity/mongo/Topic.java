package FrenchGuide.entity.mongo;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Document(collection = "topics")
@Getter
@Setter
@NoArgsConstructor
public class Topic {

	@Id
	private String id;
}
