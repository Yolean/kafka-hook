package se.yolean.kafka.hook.rest;

import java.time.Duration;
import java.util.Map;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

import com.github.dockerjava.api.command.InspectContainerResponse;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

/**
 * A single Kafka broker whose client listener requires SCRAM-SHA-512 over TLS, with ACLs.
 * The user may write to {@link #TOPIC} and nothing else, and the reader may read it.
 * Topics, users and ACLs are administered from inside the container, over a plaintext listener
 * that isn't exposed.
 */
public class SaslSslKafkaResource implements QuarkusTestResourceLifecycleManager {

  static final String IMAGE = "apache/kafka:4.4.0@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f";
  static final int CLIENT_PORT = 9095;
  static final String TOPIC = "hook.authenticated";
  static final String USERNAME = "hook-test";
  static final String PASSWORD = "hook-test-secret";
  static final String READER_USERNAME = "hook-test-reader";
  static final String READER_PASSWORD = "hook-test-reader-secret";

  static String jaasConfig(String username, String password) {
    return "org.apache.kafka.common.security.scram.ScramLoginModule required"
        + " username=\"" + username + "\" password=\"" + password + "\";";
  }

  static boolean isDockerAvailable() {
    return DockerClientFactory.instance().isDockerAvailable();
  }

  static class Broker extends GenericContainer<Broker> {

    static final String START_SCRIPT = "/tmp/start.sh";

    Broker() {
      super(DockerImageName.parse(IMAGE));
      withExposedPorts(CLIENT_PORT);
      withEnv("CLUSTER_ID", "kafka-hook-sasl-ssl-test");
      withEnv("KAFKA_NODE_ID", "1");
      withEnv("KAFKA_PROCESS_ROLES", "broker,controller");
      withEnv("KAFKA_CONTROLLER_QUORUM_VOTERS", "1@localhost:9093");
      withEnv("KAFKA_CONTROLLER_LISTENER_NAMES", "CONTROLLER");
      withEnv("KAFKA_LISTENERS", "PLAINTEXT://:9092,CONTROLLER://:9093,CLIENT://:" + CLIENT_PORT);
      withEnv("KAFKA_LISTENER_SECURITY_PROTOCOL_MAP", "PLAINTEXT:PLAINTEXT,CONTROLLER:PLAINTEXT,CLIENT:SASL_SSL");
      withEnv("KAFKA_INTER_BROKER_LISTENER_NAME", "PLAINTEXT");
      withEnv("KAFKA_SASL_ENABLED_MECHANISMS", "SCRAM-SHA-512");
      withEnv("KAFKA_LISTENER_NAME_CLIENT_SCRAM___SHA___512_SASL_JAAS_CONFIG",
          "org.apache.kafka.common.security.scram.ScramLoginModule required;");
      withEnv("KAFKA_LISTENER_NAME_CLIENT_SSL_KEYSTORE_TYPE", "PEM");
      withEnv("KAFKA_LISTENER_NAME_CLIENT_SSL_KEYSTORE_LOCATION", "/tmp/tls/tls-combined.pem");
      withEnv("KAFKA_AUTHORIZER_CLASS_NAME", "org.apache.kafka.metadata.authorizer.StandardAuthorizer");
      withEnv("KAFKA_SUPER_USERS", "User:ANONYMOUS");
      withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");
      withEnv("KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR", "1");
      withEnv("KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR", "1");
      withEnv("KAFKA_TRANSACTION_STATE_LOG_MIN_ISR", "1");
      withEnv("KAFKA_SHARE_COORDINATOR_STATE_TOPIC_REPLICATION_FACTOR", "1");
      withEnv("KAFKA_SHARE_COORDINATOR_STATE_TOPIC_MIN_ISR", "1");
      withEnv("KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS", "0");
      withEnv("KAFKA_HEAP_OPTS", "-Xmx512m -Xms512m");
      // The advertised address is the mapped port, known only once the container has started
      withCreateContainerCmdModifier(cmd -> cmd.withEntrypoint("bash"));
      withCommand("-c", "while [ ! -f " + START_SCRIPT + " ]; do sleep 0.1; done; exec bash " + START_SCRIPT);
      waitingFor(Wait.forLogMessage(".*Kafka Server started.*", 1).withStartupTimeout(Duration.ofMinutes(2)));
    }

    String bootstrap() {
      return getHost() + ":" + getMappedPort(CLIENT_PORT);
    }

    @Override
    protected void containerIsStarting(InspectContainerResponse containerInfo) {
      String host = getHost();
      String san = "DNS:localhost," + (host.matches("[0-9.]+|.*:.*") ? "IP:" : "DNS:") + host;
      // A CA and a broker certificate signed by it, the key in PKCS#8 followed by the chain
      String script = String.join("\n",
          "set -e",
          "mkdir -p /tmp/tls",
          "cd /tmp/tls",
          "openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.crt -days 1 -subj '/CN=kafka-hook test CA' 2>/dev/null",
          "openssl req -newkey rsa:2048 -nodes -keyout broker.key -out broker.csr -subj '/CN=kafka' 2>/dev/null",
          "printf 'subjectAltName=" + san + "\\nextendedKeyUsage=serverAuth\\nkeyUsage=digitalSignature,keyEncipherment\\n' > ext.cnf",
          "openssl x509 -req -in broker.csr -CA ca.crt -CAkey ca.key -set_serial 1 -days 1 -extfile ext.cnf -out broker.crt 2>/dev/null",
          "cat broker.key broker.crt ca.crt > tls-combined.pem",
          "export KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://localhost:9092,CLIENT://" + bootstrap(),
          "exec /etc/kafka/docker/run",
          "");
      copyFileToContainer(Transferable.of(script, 0755), START_SCRIPT);
    }

    void admin(String tool, String... args) {
      String[] command = new String[args.length + 3];
      command[0] = "/opt/kafka/bin/" + tool;
      command[1] = "--bootstrap-server";
      command[2] = "localhost:9092";
      System.arraycopy(args, 0, command, 3, args.length);
      try {
        ExecResult result = execInContainer(command);
        if (result.getExitCode() != 0) {
          throw new IllegalStateException(tool + " exited " + result.getExitCode()
              + ", stdout: " + result.getStdout() + ", stderr: " + result.getStderr());
        }
      } catch (java.io.IOException e) {
        throw new IllegalStateException(tool + " failed", e);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(tool + " interrupted", e);
      }
    }

    String caPem() {
      return copyFileFromContainer("/tmp/tls/ca.crt", in -> new String(in.readAllBytes()));
    }

  }

  private Broker broker;

  @Override
  public Map<String, String> start() {
    broker = new Broker();
    broker.start();
    try {
      return setUp();
    } catch (RuntimeException e) {
      broker.stop();
      throw e;
    }
  }

  private Map<String, String> setUp() {
    broker.admin("kafka-topics.sh", "--create", "--topic", TOPIC, "--partitions", "1");
    broker.admin("kafka-configs.sh", "--alter",
        "--add-config", "SCRAM-SHA-512=[iterations=8192,password=" + PASSWORD + "]",
        "--entity-type", "users", "--entity-name", USERNAME);
    broker.admin("kafka-acls.sh", "--add", "--allow-principal", "User:" + USERNAME,
        "--operation", "Write", "--operation", "Describe", "--topic", TOPIC);
    broker.admin("kafka-configs.sh", "--alter",
        "--add-config", "SCRAM-SHA-512=[iterations=8192,password=" + READER_PASSWORD + "]",
        "--entity-type", "users", "--entity-name", READER_USERNAME);
    broker.admin("kafka-acls.sh", "--add", "--allow-principal", "User:" + READER_USERNAME,
        "--operation", "Read", "--operation", "Describe", "--topic", TOPIC);
    return Map.of(
        "outgoing.hook.bootstrap.servers", broker.bootstrap(),
        "outgoing.hook.topic", TOPIC,
        "outgoing.hook.security.protocol", "SASL_SSL",
        "outgoing.hook.sasl.mechanism", "SCRAM-SHA-512",
        "outgoing.hook.sasl.jaas.config", jaasConfig(USERNAME, PASSWORD),
        "outgoing.hook.ssl.truststore.type", "PEM",
        "outgoing.hook.ssl.truststore.certificates", broker.caPem(),
        // The test profile's short timeouts are for a broker on localhost without TLS
        "outgoing.hook.request.timeout.ms", "10000",
        "outgoing.hook.max.block.ms", "15000",
        "limits.produce-timeout", "PT20S");
  }

  @Override
  public void stop() {
    if (broker != null) {
      broker.stop();
    }
  }

}
