package mb.oauth2authorizationserver.model.committee;

import java.util.Map;

/**
 * The item under review. {@code details} carries topic specific fields (track, language, level, ...).
 */
public record Submission(String title, String description, Map<String, String> details) {

    public String toPrompt() {
        StringBuilder prompt = new StringBuilder("Title: ").append(title).append("\nDescription: ").append(description).append('\n');
        if (details != null) {
            details.forEach((key, value) -> prompt.append(key).append(": ").append(value).append('\n'));
        }
        return prompt.toString();
    }
}
