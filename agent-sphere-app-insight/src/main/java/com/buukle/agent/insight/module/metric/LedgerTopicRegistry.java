package com.buukle.agent.insight.module.metric;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.List;

/** Loads the topic analysis tabs declared by the operations-ledger pack. */
@Component
public class LedgerTopicRegistry {

    private static final String LOCATION = "packs/operations-ledger/topics.yaml";

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
    private volatile List<LedgerTopicSpec> topics = List.of();

    @PostConstruct
    public void load() {
        try (InputStream input = new ClassPathResource(LOCATION).getInputStream()) {
            TopicFile file = yaml.readValue(input, TopicFile.class);
            topics = file.topics() == null ? List.of() : List.copyOf(file.topics());
        } catch (Exception e) {
            throw new IllegalStateException("unable to load ledger topics: " + e.getMessage(), e);
        }
    }

    public List<LedgerTopicSpec> all() {
        return topics;
    }

    public record TopicFile(List<LedgerTopicSpec> topics) {
    }
}
