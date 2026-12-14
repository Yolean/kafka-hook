package se.yolean.kafka;

import java.util.Optional;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.serialization.Serializer;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithName;

/**
 * To be extended and decorated with an annotation like
 * <code>@ConfigProperties(prefix = "outgoing.my-channel-name")</code>
 * and then used with {@link KafkaProps}.
 */
@ConfigMapping
public interface KafkaQuarkusProducerConfig {

  @WithName("topic")
  String getTopic();

  @WithName(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG)
  String getBootstrapServer();

  @WithName(ProducerConfig.ACKS_CONFIG)
  String getAcks();

  @WithName(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG)
  Boolean getEnableIdempotence();

  @WithName(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG)
  Class<? extends Serializer<?>> getKeySerializer();

  @WithName(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG)
  Class<? extends Serializer<?>> getValueSerializer();

  @WithName(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG)
  Optional<Integer> getRequestTimeoutMs();

  @WithName(ProducerConfig.MAX_BLOCK_MS_CONFIG)
  Optional<Integer> getMaxBlockMs();

  /**
   * Unset means the client's default, PLAINTEXT.
   * With prefix <code>outgoing.hook</code> the env name is <code>OUTGOING_HOOK_SECURITY_PROTOCOL</code>,
   * and likewise for the properties below.
   */
  @WithName(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG)
  Optional<String> getSecurityProtocol();

  @WithName(SaslConfigs.SASL_MECHANISM)
  Optional<String> getSaslMechanism();

  @WithName(SaslConfigs.SASL_JAAS_CONFIG)
  Optional<String> getSaslJaasConfig();

  /**
   * <code>PEM</code> to trust the CA certificate(s) given in {@link #getSslTruststoreCertificates()}
   * or in the file at {@link #getSslTruststoreLocation()}.
   */
  @WithName(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG)
  Optional<String> getSslTruststoreType();

  @WithName(SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG)
  Optional<String> getSslTruststoreCertificates();

  @WithName(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG)
  Optional<String> getSslTruststoreLocation();

}
