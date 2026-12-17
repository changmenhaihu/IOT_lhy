package org.lhy.iotplatform;

import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class IotPlatformApplicationTests extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Environment environment;

    @Test
    void contextLoads() {
    }

    @Test
    void testcontainersProvideDatabaseAndBroker() {
        String datasourceUrl = environment.getProperty("spring.datasource.url");
        assertThat(datasourceUrl)
                .contains(":" + MYSQL.getMappedPort(3306) + "/iot_platform")
                .doesNotContain(":3307/");

        Integer deviceCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM device WHERE device_id = 'sim-01' AND enabled = 1", Integer.class);
        assertThat(deviceCount).isEqualTo(1);
        String pointKey = jdbcTemplate.queryForObject(
                "SELECT point_key FROM device_point WHERE device_id = 'sim-01'", String.class);
        assertThat(pointKey).isEqualTo("value");
        Integer taskCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM collection_task WHERE device_id = 'sim-01'", Integer.class);
        assertThat(taskCount).isEqualTo(1);

        String brokerUrl = environment.getProperty("iot.mqtt.broker-url");
        assertThat(brokerUrl).isEqualTo("tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883));
        assertThat(EMQX.getMappedPort(1883)).isNotEqualTo(1883);
    }
}
