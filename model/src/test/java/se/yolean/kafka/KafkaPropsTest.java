package se.yolean.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashMap;
import java.util.Map;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.junit.jupiter.api.Test;

import io.smallrye.config.EnvConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;

public class KafkaPropsTest {

  static final String PREFIX = "outgoing.hook";

  static final String CA_PEM = "-----BEGIN CERTIFICATE-----\nMIIB\n-----END CERTIFICATE-----\n";

  static final String JAAS = "org.apache.kafka.common.security.scram.ScramLoginModule required"
      + " username=\"ns.access\" password=\"secret\";";

  /**
   * The mapping as a deployment's env gives it.
   */
  static Map<String, Object> fromEnv(Map<String, String> extra) {
    Map<String, String> env = new HashMap<>();
    env.put("OUTGOING_HOOK_TOPIC", "t");
    env.put("OUTGOING_HOOK_BOOTSTRAP_SERVERS", "kafka:9095");
    env.put("OUTGOING_HOOK_ACKS", "all");
    env.put("OUTGOING_HOOK_ENABLE_IDEMPOTENCE", "true");
    env.put("OUTGOING_HOOK_KEY_SERIALIZER", "org.apache.kafka.common.serialization.StringSerializer");
    env.put("OUTGOING_HOOK_VALUE_SERIALIZER", "org.apache.kafka.common.serialization.StringSerializer");
    env.putAll(extra);
    SmallRyeConfig config = new SmallRyeConfigBuilder()
        .withSources(new EnvConfigSource(env, 300))
        .withMapping(KafkaQuarkusProducerConfig.class, PREFIX)
        .build();
    return KafkaProps.fromQuarkusOutgoingConfig(config.getConfigMapping(KafkaQuarkusProducerConfig.class, PREFIX));
  }

  @Test
  void testWithoutSecurityProperties() {
    Map<String, Object> props = fromEnv(Map.of());
    assertEquals("kafka:9095", props.get(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG));
    assertEquals(true, props.get(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG));
    assertEquals("all", props.get(ProducerConfig.ACKS_CONFIG));
    assertFalse(props.containsKey(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
    assertFalse(props.containsKey(SaslConfigs.SASL_MECHANISM));
    assertFalse(props.containsKey(SaslConfigs.SASL_JAAS_CONFIG));
    assertFalse(props.containsKey(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG));
    assertFalse(props.containsKey(SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG));
    assertFalse(props.containsKey(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG));
  }

  @Test
  void testSaslSslFromEnv() {
    Map<String, Object> props = fromEnv(Map.of(
        "OUTGOING_HOOK_SECURITY_PROTOCOL", "SASL_SSL",
        "OUTGOING_HOOK_SASL_MECHANISM", "SCRAM-SHA-512",
        "OUTGOING_HOOK_SASL_JAAS_CONFIG", JAAS,
        "OUTGOING_HOOK_SSL_TRUSTSTORE_TYPE", "PEM",
        "OUTGOING_HOOK_SSL_TRUSTSTORE_CERTIFICATES", CA_PEM));
    assertEquals("SASL_SSL", props.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
    assertEquals("SCRAM-SHA-512", props.get(SaslConfigs.SASL_MECHANISM));
    assertEquals(JAAS, props.get(SaslConfigs.SASL_JAAS_CONFIG));
    assertEquals("PEM", props.get(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG));
    assertEquals(CA_PEM, props.get(SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG));
    assertFalse(props.containsKey(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG));
    assertEquals(true, props.get(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG));
  }

  @Test
  void testSaslPlaintextWithTruststoreTypeAndEmptyCertificates() {
    // An optional secretKeyRef to a CA that a cluster without TLS doesn't have
    Map<String, Object> props = fromEnv(Map.of(
        "OUTGOING_HOOK_SECURITY_PROTOCOL", "SASL_PLAINTEXT",
        "OUTGOING_HOOK_SASL_MECHANISM", "SCRAM-SHA-512",
        "OUTGOING_HOOK_SASL_JAAS_CONFIG", JAAS,
        "OUTGOING_HOOK_SSL_TRUSTSTORE_TYPE", "PEM",
        "OUTGOING_HOOK_SSL_TRUSTSTORE_CERTIFICATES", ""));
    assertEquals("SASL_PLAINTEXT", props.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
    assertFalse(props.containsKey(SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG));
  }

  @Test
  void testTruststoreLocation() {
    Map<String, Object> props = fromEnv(Map.of(
        "OUTGOING_HOOK_SSL_TRUSTSTORE_TYPE", "PEM",
        "OUTGOING_HOOK_SSL_TRUSTSTORE_LOCATION", "/etc/kafka-client/ca.crt"));
    assertEquals("/etc/kafka-client/ca.crt", props.get(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG));
  }

}
