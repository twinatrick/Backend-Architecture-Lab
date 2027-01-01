package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Exception.CompensationConflictException;
import com.example.BackendArchitectureLab.Exception.CompensationDeadEventException;
import com.example.BackendArchitectureLab.Exception.ResourceConflictException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Exception.UnsupportedCompensationActionException;
import com.example.BackendArchitectureLab.Exception.UnsupportedEventVersionException;
import com.example.BackendArchitectureLab.Event.CompensationEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@Configuration
public class KafkaCompensationConfig {

    @Value("${spring.kafka.bootstrap-servers:localhost:9092}")
    private String bootstrapServers;

    @Value("${spring.kafka.consumer.group-id:compensation-group}")
    private String consumerGroupId;

    @Bean
    public ProducerFactory<String, CompensationEvent> compensationProducerFactory(ObjectMapper objectMapper) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        return new DefaultKafkaProducerFactory<>(props, new StringSerializer(), new JsonSerializer<>(objectMapper));
    }

    @Bean
    public KafkaTemplate<String, CompensationEvent> compensationKafkaTemplate(
            ProducerFactory<String, CompensationEvent> compensationProducerFactory) {
        return new KafkaTemplate<>(compensationProducerFactory);
    }

    @Bean
    public KafkaTemplate<Object, Object> compensationDltKafkaTemplate(ObjectMapper objectMapper) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        Map<Class<?>, Serializer<?>> keyDelegates = new LinkedHashMap<>();
        keyDelegates.put(byte[].class, new ByteArraySerializer());
        keyDelegates.put(String.class, new StringSerializer());
        Map<Class<?>, Serializer<?>> valueDelegates = new LinkedHashMap<>();
        valueDelegates.put(byte[].class, new ByteArraySerializer());
        valueDelegates.put(Object.class, new JsonSerializer<>(objectMapper));
        ProducerFactory<Object, Object> pf = new DefaultKafkaProducerFactory<>(
                props,
                new DelegatingByTypeSerializer(keyDelegates, true),
                new DelegatingByTypeSerializer(valueDelegates, true));
        return new KafkaTemplate<>(pf);
    }

    @Bean
    public ConsumerFactory<String, CompensationEvent> compensationConsumerFactory(ObjectMapper objectMapper) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, consumerGroupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        JsonDeserializer<CompensationEvent> deserializer = new JsonDeserializer<>(
                CompensationEvent.class, objectMapper, false);
        deserializer.addTrustedPackages("com.example.BackendArchitectureLab.Event");
        return new DefaultKafkaConsumerFactory<>(
                props,
                new ErrorHandlingDeserializer<>(new StringDeserializer()),
                new ErrorHandlingDeserializer<>(deserializer));
    }

    @Bean(name = "compensationKafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, CompensationEvent> compensationKafkaListenerContainerFactory(
            ConsumerFactory<String, CompensationEvent> compensationConsumerFactory,
            KafkaTemplate<Object, Object> compensationDltKafkaTemplate) {
        ConcurrentKafkaListenerContainerFactory<String, CompensationEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(compensationConsumerFactory);
        DeadLetterPublishingRecoverer recoverer =
                new DeadLetterPublishingRecoverer(compensationDltKafkaTemplate);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 4L));
        errorHandler.addNotRetryableExceptions(
                UnsupportedEventVersionException.class,
                UnsupportedCompensationActionException.class,
                CompensationConflictException.class,
                ResourceNotFoundException.class,
                ResourceConflictException.class,
                IllegalArgumentException.class,
                CompensationDeadEventException.class);
        factory.setCommonErrorHandler(errorHandler);
        return factory;
    }
}
