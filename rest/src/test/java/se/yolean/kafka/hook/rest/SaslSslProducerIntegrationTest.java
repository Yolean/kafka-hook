package se.yolean.kafka.hook.rest;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.errors.SaslAuthenticationException;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import se.yolean.kafka.KafkaProps;
import se.yolean.kafka.hook.ProducerConfiguration;

/**
 * The hook's producer configured, as a deployment would be, with SCRAM credentials and a PEM CA.
 */
@QuarkusTest
@QuarkusTestResource(value = SaslSslKafkaResource.class, restrictToAnnotatedClass = true)
@EnabledIf(value = "se.yolean.kafka.hook.rest.SaslSslKafkaResource#isDockerAvailable",
    disabledReason = "Needs Docker for a Kafka broker with SASL_SSL")
public class SaslSslProducerIntegrationTest {

  @Inject ProducerConfiguration config;

  @Test
  public void testProduceAuthenticated() {
    String payload = "authenticated-" + System.nanoTime();
    given()
      .contentType(ContentType.TEXT)
      .accept(ContentType.JSON)
      .body(payload.getBytes())
      .when().post("/hook/v1/authenticated")
      .then()
        .statusCode(202);

    Map<String, Object> props = KafkaProps.fromQuarkusOutgoingConfig(config);
    Map<String, Object> consumerProps = new HashMap<>();
    for (String key : List.of(
        CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG,
        CommonClientConfigs.SECURITY_PROTOCOL_CONFIG,
        SaslConfigs.SASL_MECHANISM,
        SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG,
        SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG)) {
      consumerProps.put(key, props.get(key));
    }
    consumerProps.put(SaslConfigs.SASL_JAAS_CONFIG,
        SaslSslKafkaResource.jaasConfig(SaslSslKafkaResource.READER_USERNAME, SaslSslKafkaResource.READER_PASSWORD));
    List<String> values = new ArrayList<>();
    try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerProps, new StringDeserializer(), new StringDeserializer())) {
      TopicPartition tp = new TopicPartition(SaslSslKafkaResource.TOPIC, 0);
      consumer.assign(List.of(tp));
      consumer.seekToBeginning(List.of(tp));
      long deadline = System.currentTimeMillis() + 30000;
      while (!values.contains(payload) && System.currentTimeMillis() < deadline) {
        for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
          values.add(record.value());
        }
      }
    }
    assertTrue(values.contains(payload), "Should have read the produced record, got " + values);
  }

  @Test
  public void testWrongPasswordRefused() {
    Map<String, Object> props = KafkaProps.fromQuarkusOutgoingConfig(config);
    assertEquals("SASL_SSL", props.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
    props.put(SaslConfigs.SASL_JAAS_CONFIG,
        SaslSslKafkaResource.jaasConfig(SaslSslKafkaResource.USERNAME, "wrong-password"));
    try (KafkaProducer<String, String> producer = new KafkaProducer<>(props, new StringSerializer(), new StringSerializer())) {
      ExecutionException e = assertThrows(ExecutionException.class, () -> producer
          .send(new ProducerRecord<>(SaslSslKafkaResource.TOPIC, "k", "refused"))
          .get(30, TimeUnit.SECONDS));
      assertInstanceOf(SaslAuthenticationException.class, e.getCause());
      // Refused by the broker, not by a failure in the client before the password was sent
      assertTrue(e.getCause().getMessage().contains("invalid credentials"), e.getCause().getMessage());
    }
  }

}
