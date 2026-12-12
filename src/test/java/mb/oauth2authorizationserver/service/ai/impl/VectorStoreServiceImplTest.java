package mb.oauth2authorizationserver.service.ai.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VectorStoreServiceImplTest {

    @Mock
    private VectorStore vectorStore;

    @Mock(answer = RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    @Captor
    private ArgumentCaptor<SearchRequest> searchCaptor;

    @Captor
    private ArgumentCaptor<List<Document>> documentsCaptor;

    @Test
    void getDocuments_ShouldAddSampleDocumentsAndReturnSearchResults_WhenQueryIsGiven() {
        // Arrange
        List<Document> found = List.of(new Document("found"));
        when(vectorStore.similaritySearch(org.mockito.ArgumentMatchers.any(SearchRequest.class))).thenReturn(found);
        VectorStoreServiceImpl service = new VectorStoreServiceImpl(vectorStore, chatClient);

        // Act
        List<Document> result = service.getDocuments("salvation");

        // Assertions
        assertThat(result).isSameAs(found);
        verify(vectorStore).add(documentsCaptor.capture());
        assertThat(documentsCaptor.getValue()).hasSize(3);
        verify(vectorStore).similaritySearch(searchCaptor.capture());
        assertThat(searchCaptor.getValue().getQuery()).isEqualTo("salvation");
        assertThat(searchCaptor.getValue().getTopK()).isEqualTo(5);
    }

    @Test
    void chat_ShouldReturnModelAnswer_WhenQuestionIsAsked() {
        // Arrange
        when(chatClient.prompt().user("question").call().content()).thenReturn("answer");
        VectorStoreServiceImpl service = new VectorStoreServiceImpl(vectorStore, chatClient);

        // Act
        String answer = service.chat("question");

        // Assertions
        assertThat(answer).isEqualTo("answer");
    }
}
