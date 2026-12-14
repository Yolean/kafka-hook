package se.yolean.kafka;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;

public abstract class KafkaProps {

  public static final Duration PRODUCER_CLOSE_TIMEOUT = Duration.ofSeconds(10);

  static public Map<String,Object> fromQuarkusOutgoingConfig(KafkaQuarkusProducerConfig c) {
    Map<String, Object> props = new HashMap<>(16);
    props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, c.getBootstrapServer());
    props.put(ProducerConfig.ACKS_CONFIG, c.getAcks());
    props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, c.getEnableIdempotence());
    props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, c.getKeySerializer());
    props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, c.getValueSerializer());
    if (c.getRequestTimeoutMs().isPresent()) {
      props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, c.getRequestTimeoutMs().orElseThrow());
    }
    if (c.getMaxBlockMs().isPresent()) {
      props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, c.getMaxBlockMs().orElseThrow());
    }
    // Security properties are passed through only when set, so the client's defaults apply otherwise
    putIfPresent(props, CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, c.getSecurityProtocol());
    putIfPresent(props, SaslConfigs.SASL_MECHANISM, c.getSaslMechanism());
    putIfPresent(props, SaslConfigs.SASL_JAAS_CONFIG, c.getSaslJaasConfig());
    putIfPresent(props, SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, c.getSslTruststoreType());
    putIfPresent(props, SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG, c.getSslTruststoreCertificates());
    putIfPresent(props, SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, c.getSslTruststoreLocation());
    return props;
  }

  private static void putIfPresent(Map<String, Object> props, String key, Optional<String> value) {
    value.ifPresent(v -> props.put(key, v));
  }

}
