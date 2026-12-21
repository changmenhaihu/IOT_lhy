package org.lhy.modbusdriver.collector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.config.MqttProperties;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MqttGatewayTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void rejectsInvalidCollectorId() {
        MqttGateway blank = gateway("   ");
        assertThatThrownBy(blank::init)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("iot.collector.id");

        MqttGateway withSpace = gateway("bad id");
        assertThatThrownBy(withSpace::init).isInstanceOf(IllegalStateException.class);

        MqttGateway withSlash = gateway("bad/id");
        assertThatThrownBy(withSlash::init).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void buildsRetainedLwtWillWithStableStatusTimestamp() throws Exception {
        MqttProperties mqttProperties = new MqttProperties();
        mqttProperties.setQos(1);
        MqttGateway gateway = new MqttGateway(mqttProperties, collectorProperties(" col_A-01 "), objectMapper);

        gateway.init();

        assertThat(gateway.getCollectorId()).isEqualTo("col_A-01");
        assertThat(gateway.getCollectorStatusTopic()).isEqualTo("collector/col_A-01/status");
        long statusEpochMs = gateway.getStatusEpochMs();
        assertThat(statusEpochMs).isPositive();

        MqttConnectOptions options = gateway.buildConnectOptions();
        assertThat(options.isAutomaticReconnect()).isTrue();
        assertThat(options.getWillDestination()).isEqualTo("collector/col_A-01/status");
        MqttMessage will = options.getWillMessage();
        assertThat(will).isNotNull();
        assertThat(will.isRetained()).isTrue();
        assertThat(will.getQos()).isEqualTo(1);

        JsonNode json = objectMapper.readTree(will.getPayload());
        assertThat(json.get("collectorId").asText()).isEqualTo("col_A-01");
        assertThat(json.get("status").asText()).isEqualTo("OFFLINE");
        assertThat(json.get("reason").asText()).isEqualTo("LWT");
        assertThat(json.get("timestamp").asLong()).isEqualTo(statusEpochMs);
        assertThat(gateway.getStatusEpochMs()).isEqualTo(statusEpochMs);
    }

    @Test
    void retriesInitialConnectUntilSuccess() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        MqttProperties props = retryProps(3);
        MqttGateway gateway = new MqttGateway(props, collectorProperties("col_A-01"), objectMapper) {
            @Override
            void connectOnce() throws MqttException {
                if (attempts.incrementAndGet() < 3) {
                    throw new MqttException(MqttException.REASON_CODE_BROKER_UNAVAILABLE);
                }
            }
        };

        gateway.connect();

        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    void propagatesLastFailureWhenAllAttemptsExhausted() {
        AtomicInteger attempts = new AtomicInteger();
        MqttGateway gateway = new MqttGateway(retryProps(3), collectorProperties("col_A-01"), objectMapper) {
            @Override
            void connectOnce() throws MqttException {
                attempts.incrementAndGet();
                throw new MqttException(MqttException.REASON_CODE_BROKER_UNAVAILABLE);
            }
        };

        assertThatThrownBy(gateway::connect)
                .isInstanceOf(MqttException.class)
                .extracting("reasonCode")
                .isEqualTo((int) MqttException.REASON_CODE_BROKER_UNAVAILABLE);
        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    void doesNotRetryWhenFirstAttemptSucceeds() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        MqttGateway gateway = new MqttGateway(retryProps(4), collectorProperties("col_A-01"), objectMapper) {
            @Override
            void connectOnce() {
                attempts.incrementAndGet();
            }
        };

        gateway.connect();

        assertThat(attempts.get()).isEqualTo(1);
    }

    @Test
    void clampsAttemptsToOneWhenConfiguredBelowOne() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        MqttGateway gateway = new MqttGateway(retryProps(0), collectorProperties("col_A-01"), objectMapper) {
            @Override
            void connectOnce() throws MqttException {
                attempts.incrementAndGet();
                throw new MqttException(MqttException.REASON_CODE_BROKER_UNAVAILABLE);
            }
        };

        assertThatThrownBy(gateway::connect).isInstanceOf(MqttException.class);
        assertThat(attempts.get()).isEqualTo(1);
    }

    @Test
    void appliesCappedExponentialBackoff() {
        MqttGateway gateway = new MqttGateway(new MqttProperties(), collectorProperties("col_A-01"), objectMapper);

        assertThat(gateway.retryDelayMs(500, 5000, 1)).isEqualTo(500);
        assertThat(gateway.retryDelayMs(500, 5000, 2)).isEqualTo(1000);
        assertThat(gateway.retryDelayMs(500, 5000, 3)).isEqualTo(2000);
        assertThat(gateway.retryDelayMs(500, 5000, 4)).isEqualTo(4000);
        assertThat(gateway.retryDelayMs(500, 5000, 5)).isEqualTo(5000);
        assertThat(gateway.retryDelayMs(500, 5000, 10)).isEqualTo(5000);
    }

    private MqttProperties retryProps(int attempts) {
        MqttProperties props = new MqttProperties();
        props.setConnectAttempts(attempts);
        props.setConnectRetryBaseDelayMs(0);
        props.setConnectRetryMaxDelayMs(0);
        return props;
    }

    private MqttGateway gateway(String collectorId) {
        return new MqttGateway(new MqttProperties(), collectorProperties(collectorId), objectMapper);
    }

    private CollectorProperties collectorProperties(String id) {
        CollectorProperties properties = new CollectorProperties();
        properties.setId(id);
        return properties;
    }
}
