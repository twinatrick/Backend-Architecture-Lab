package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Event.AlarmEvent;
import com.example.BackendArchitectureLab.Event.CacheStatsEvent;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Configuration
public class KafkaConfig {

    public static final String SOCKET_SEND_TOPIC = "socketSend";
    public static final String SOCKET_SEND_DLT_TOPIC = "socketSend.DLT";
    public static final String CACHE_STATS_TOPIC = "cache-stats";
    public static final String CACHE_STATS_DLT_TOPIC = "cache-stats.DLT";

    private static final Logger LOGGER = LoggerFactory.getLogger(KafkaConfig.class);

    @Value("${spring.kafka.bootstrap-servers:}")
    private String configuredBootstrapServers;

    @Value("${app.in-docker:false}")
    private boolean inDocker;

    @Value("${kafka.consumer.group-id:myGroup}")
    private String groupId;

    @Bean
    public NewTopic socketSendDltTopic() {
        return TopicBuilder.name(SOCKET_SEND_DLT_TOPIC).partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic cacheStatsDltTopic() {
        return TopicBuilder.name(CACHE_STATS_DLT_TOPIC).partitions(1).replicas(1).build();
    }

    @Bean
    public ProducerFactory<String, String> alarmProducerFactory() {
        Map<String, Object> props = baseIdempotentProducerProps();
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        return new DefaultKafkaProducerFactory<>(props);
    }

    @Bean
    public KafkaTemplate<String, String> alarmKafkaTemplate(ProducerFactory<String, String> alarmProducerFactory) {
        return new KafkaTemplate<>(alarmProducerFactory);
    }

    @Bean
    public KafkaTemplate<String, CacheStatsEvent> cacheStatsKafkaTemplate() {
        Map<String, Object> props = baseIdempotentProducerProps();
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        ProducerFactory<String, CacheStatsEvent> factory = new DefaultKafkaProducerFactory<>(props);
        return new KafkaTemplate<>(factory);
    }

    @Bean
    public KafkaTemplate<Object, Object> dltKafkaTemplate(ObjectMapper objectMapper) {
        Map<String, Object> props = baseIdempotentProducerProps();
        Map<Class<?>, Serializer<?>> delegates = new LinkedHashMap<>();
        delegates.put(byte[].class, new ByteArraySerializer());
        delegates.put(String.class, new StringSerializer());
        delegates.put(Object.class, new JsonSerializer<>(objectMapper));
        DelegatingByTypeSerializer keySerializer = new DelegatingByTypeSerializer(delegates, true);
        DelegatingByTypeSerializer valueSerializer = new DelegatingByTypeSerializer(delegates, true);
        ProducerFactory<Object, Object> factory = new DefaultKafkaProducerFactory<>(
                props,
                keySerializer,
                valueSerializer
        );
        return new KafkaTemplate<>(factory);
    }

    @Bean
    public DeadLetterPublishingRecoverer alertDeadLetterPublishingRecoverer(
            KafkaOperations<Object, Object> dltKafkaTemplate
    ) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                dltKafkaTemplate,
                (record, exception) -> new TopicPartition(record.topic() + ".DLT", record.partition())
        );
        recoverer.setFailIfSendResultIsError(true);
        recoverer.setWaitForSendResultTimeout(Duration.ofSeconds(5));
        return recoverer;
    }

    @Bean
    public ConsumerFactory<String, List<AlarmEvent>> alarmMessageConsumerFactory(ObjectMapper objectMapper) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, resolveBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        JsonDeserializer<List<AlarmEvent>> jsonDeserializer = new JsonDeserializer<>(
                new TypeReference<>() {},
                objectMapper,
                false
        );
        jsonDeserializer.addTrustedPackages("com.example.BackendArchitectureLab");
        ErrorHandlingDeserializer<List<AlarmEvent>> valueDeserializer =
                new ErrorHandlingDeserializer<>(jsonDeserializer);
        ErrorHandlingDeserializer<String> keyDeserializer =
                new ErrorHandlingDeserializer<>(new StringDeserializer());
        return new DefaultKafkaConsumerFactory<>(props, keyDeserializer, valueDeserializer);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, CacheStatsEvent> cacheStatsKafkaListenerContainerFactory(
            DeadLetterPublishingRecoverer alertDeadLetterPublishingRecoverer
    ) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, resolveBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        JsonDeserializer<CacheStatsEvent> jsonDeserializer = new JsonDeserializer<>(CacheStatsEvent.class);
        jsonDeserializer.addTrustedPackages("com.example.BackendArchitectureLab");
        ErrorHandlingDeserializer<CacheStatsEvent> valueDeserializer =
                new ErrorHandlingDeserializer<>(jsonDeserializer);
        ErrorHandlingDeserializer<String> keyDeserializer =
                new ErrorHandlingDeserializer<>(new StringDeserializer());

        DefaultKafkaConsumerFactory<String, CacheStatsEvent> cf =
                new DefaultKafkaConsumerFactory<>(props, keyDeserializer, valueDeserializer);

        ConcurrentKafkaListenerContainerFactory<String, CacheStatsEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(cf);
        factory.setCommonErrorHandler(buildRecoveringErrorHandler(alertDeadLetterPublishingRecoverer, 2L));
        return factory;
    }

    @Bean(name = "alarmMessageKafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, List<AlarmEvent>> alarmMessageKafkaListenerContainerFactory(
            ConsumerFactory<String, List<AlarmEvent>> alarmMessageConsumerFactory,
            DeadLetterPublishingRecoverer alertDeadLetterPublishingRecoverer
    ) {
        ConcurrentKafkaListenerContainerFactory<String, List<AlarmEvent>> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(alarmMessageConsumerFactory);
        factory.setCommonErrorHandler(buildRecoveringErrorHandler(alertDeadLetterPublishingRecoverer, 4L));
        return factory;
    }

    @Bean(name = "dltRawKafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<byte[], byte[]> dltRawKafkaListenerContainerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, resolveBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId + "-dlt-inbox");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);

        DefaultKafkaConsumerFactory<byte[], byte[]> consumerFactory = new DefaultKafkaConsumerFactory<>(
                props,
                new ByteArrayDeserializer(),
                new ByteArrayDeserializer()
        );
        ConcurrentKafkaListenerContainerFactory<byte[], byte[]> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(new FixedBackOff(1000L, 2L));
        errorHandler.setAckAfterHandle(false);
        factory.setCommonErrorHandler(errorHandler);
        return factory;
    }

    public static DefaultErrorHandler buildRecoveringErrorHandler(
            DeadLetterPublishingRecoverer recoverer,
            long maxAttempts
    ) {
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, maxAttempts));
        errorHandler.addNotRetryableExceptions(DeserializationException.class, IllegalArgumentException.class);
        errorHandler.setAckAfterHandle(false);
        return errorHandler;
    }

    private Map<String, Object> baseIdempotentProducerProps() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, resolveBootstrapServers());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        return props;
    }

    private String resolveBootstrapServers() {
        if (configuredBootstrapServers != null && !configuredBootstrapServers.isBlank()) {
            LOGGER.info("Kafka bootstrap servers from Config: {}", configuredBootstrapServers);
            return configuredBootstrapServers;
        }

        String resolved = inDocker ? "kafka:9092" : "localhost:9092";
        LOGGER.info("Kafka bootstrap servers resolved by APP_IN_DOCKER({}): {}", inDocker, resolved);
        return resolved;
    }
}
