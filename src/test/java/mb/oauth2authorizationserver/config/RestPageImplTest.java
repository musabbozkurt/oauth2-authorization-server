package mb.oauth2authorizationserver.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RestPageImplTest {

    @ParameterizedTest
    @CsvSource({
            "2, 5, 42, 2, 5, 42",
            ", 5, 42, 0, 5, 42",
            "2, , 42, 2, 2, 42",
            "2, 5, , 2, 5, 12",
            ", , , 0, 2, 2"
    })
    void constructor_ShouldPreserveFlatMetadataAndApplyDefaults_WhenPageInfoIsNull(Integer number, Integer size, Long totalElements, int expectedNumber, int expectedSize, long expectedTotal) {
        // Arrange
        List<String> content = List.of("first", "second");

        // Act
        var page = new RestPageImpl<>(content, number, size, totalElements, null);

        // Assertions
        assertThat(page.getNumber()).isEqualTo(expectedNumber);
        assertThat(page.getSize()).isEqualTo(expectedSize);
        assertThat(page.getTotalElements()).isEqualTo(expectedTotal);
        assertThat(page.getContent()).containsExactly("first", "second");
    }

    @Test
    void constructor_ShouldPreferNestedMetadata_WhenBothMetadataTypesAreProvided() {
        // Arrange
        var metadata = new RestPageImpl.PageInfo(3, 4, 42, 11);

        // Act
        var page = new RestPageImpl<>(List.of("first", "second"), 2, 5, 100L, metadata);

        // Assertions
        assertThat(page.getNumber()).isEqualTo(3);
        assertThat(page.getSize()).isEqualTo(4);
        assertThat(page.getTotalElements()).isEqualTo(42);
    }

    @Test
    void deserialize_ShouldReturnEqualPages_WhenLegacyAndNestedResponsesAreProvided() {
        // Arrange
        var mapper = JsonMapper.builder().build();
        var type = mapper.getTypeFactory().constructParametricType(RestPageImpl.class, String.class);

        // Act
        RestPageImpl<String> legacy = mapper.readValue("""
                {"content":["first","second"],"number":2,"size":5,"totalElements":42,"ignored":true}
                """, type);
        RestPageImpl<String> nested = mapper.readValue("""
                {"content":["first","second"],"page":{"number":2,"size":5,"totalElements":42,"totalPages":9}}
                """, type);

        // Assertions
        assertThat(legacy.getContent()).containsExactly("first", "second");
        assertThat(nested).isEqualTo(legacy);
    }

    @Test
    void constructor_ShouldReturnEmptyPage_WhenContentIsEmptyAndMetadataIsProvided() {
        // Arrange
        // Act
        var page = new RestPageImpl<>(List.of(), 0, 5, 0L, null);

        // Assertions
        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isZero();
    }

    @Test
    void constructor_ShouldThrowIllegalArgumentException_WhenContentIsEmptyAndSizeIsMissing() {
        // Arrange
        // Act
        // Assertions
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new RestPageImpl<>(List.of(), null, null, null, null));
    }
}
