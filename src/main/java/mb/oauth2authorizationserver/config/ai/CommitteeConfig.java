package mb.oauth2authorizationserver.config.ai;

import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.checkpoint.FileCheckpointStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.File;

@Configuration
public class CommitteeConfig {

    /**
     * Saves every committee run after each step so a paused run survives an application restart.
     */
    @Bean
    CheckpointStore committeeCheckpointStore(@Value("${app.committee.checkpoint-dir:checkpoints}") String directory) {
        return new FileCheckpointStore(new File(directory));
    }
}
