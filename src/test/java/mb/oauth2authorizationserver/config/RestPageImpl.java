package mb.oauth2authorizationserver.config;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Objects;

@JsonIgnoreProperties(ignoreUnknown = true)
public class RestPageImpl<T> extends PageImpl<T> {

    @JsonCreator
    public RestPageImpl(@JsonProperty("content") List<T> content,
                        @JsonProperty("number") Integer number,
                        @JsonProperty("size") Integer size,
                        @JsonProperty("totalElements") Long totalElements,
                        @JsonProperty("page") PageInfo page) {
        super(content, resolvePageRequest(content, number, size, page), resolveTotalElements(content, totalElements, page));
    }

    private static PageRequest resolvePageRequest(List<?> content, Integer number, Integer size, PageInfo page) {
        if (page != null) {
            return PageRequest.of(page.number(), page.size());
        }
        return PageRequest.of(Objects.requireNonNullElse(number, 0), Objects.requireNonNullElse(size, content.size()));
    }

    private static long resolveTotalElements(List<?> content, Long totalElements, PageInfo page) {
        if (page != null) {
            return page.totalElements();
        }
        return Objects.requireNonNullElse(totalElements, (long) content.size());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PageInfo(@JsonProperty("number") int number,
                           @JsonProperty("size") int size,
                           @JsonProperty("totalElements") long totalElements,
                           @JsonProperty("totalPages") int totalPages) {
    }
}
