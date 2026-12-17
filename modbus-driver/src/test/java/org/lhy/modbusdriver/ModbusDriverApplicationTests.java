package org.lhy.modbusdriver;

import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.TaskRegistry;
import org.lhy.modbusdriver.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

class ModbusDriverApplicationTests extends AbstractIntegrationTest {

    @Autowired
    private Environment environment;

    @Autowired
    private TaskRegistry taskRegistry;

    @Test
    void contextLoads() {
    }

    @Test
    void testcontainersProvideBrokerAndConfigStub() {
        String brokerUrl = environment.getProperty("iot.mqtt.broker-url");
        assertThat(brokerUrl).isEqualTo("tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883));
        assertThat(EMQX.getMappedPort(1883)).isNotEqualTo(1883);

        String configUrl = environment.getProperty("iot.collector.config-url");
        assertThat(configUrl).isEqualTo("http://127.0.0.1:" + CONFIG_STUB_PORT + "/api/collector/config");
        assertThat(configUrl).doesNotContain("8080");
        assertThat(CONFIG_REQUEST_COUNT.get()).isGreaterThanOrEqualTo(1);

        assertThat(taskRegistry.findPoint("sim-01", "value")).isNull();
    }
}
