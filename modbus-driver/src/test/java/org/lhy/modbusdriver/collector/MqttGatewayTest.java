package org.lhy.modbusdriver.collector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.config.MqttProperties;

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

    private MqttGateway gateway(String collectorId) {
        return new MqttGateway(new MqttProperties(), collectorProperties(collectorId), objectMapper);
    }

    private CollectorProperties collectorProperties(String id) {
        CollectorProperties properties = new CollectorProperties();
        properties.setId(id);
        return properties;
    }
}
