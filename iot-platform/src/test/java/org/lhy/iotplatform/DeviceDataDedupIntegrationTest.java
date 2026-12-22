package org.lhy.iotplatform;

import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.service.impl.DeviceDataServiceImpl;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceDataDedupIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private DeviceDataServiceImpl deviceDataService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void dedupSchemaIsInPlace() {
        String nullable = jdbcTemplate.queryForObject(
                "SELECT IS_NULLABLE FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'device_data' "
                        + "AND COLUMN_NAME = 'event_time'", String.class);
        Integer indexCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.STATISTICS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'device_data' "
                        + "AND INDEX_NAME = 'uk_device_point_event' AND SEQ_IN_INDEX = 1 "
                        + "AND NON_UNIQUE = 0", Integer.class);
        assertThat(indexCount).isEqualTo(1);
        assertThat(nullable).isEqualTo("NO");
    }

    @Test
    void sameDevicePointEventTimeKeepsOnlyOneRow() {
        String eventTime = "2026-12-21T10:15:30.123Z";
        String json = "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":7.5,\"eventTime\":\""
                + eventTime + "\"}";

        deviceDataService.onMessage("sim-01", json);
        deviceDataService.onMessage("sim-01", json);
        deviceDataService.flush();

        LocalDateTime eventAt = LocalDateTime.ofInstant(Instant.parse(eventTime), ZONE);
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM device_data WHERE device_id = 'sim-01' "
                        + "AND point_key = 'value' AND event_time = ?", Integer.class, eventAt);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void differentEventTimeKeepsBothRows() {
        String t1 = "2026-12-21T10:16:00.000Z";
        String t2 = "2026-12-21T10:17:00.000Z";
        deviceDataService.onMessage("sim-01", dataJson(t1, 1.0));
        deviceDataService.onMessage("sim-01", dataJson(t2, 2.0));
        deviceDataService.flush();

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM device_data WHERE device_id = 'sim-01' "
                        + "AND point_key = 'value' AND event_time IN (?, ?)", Integer.class,
                LocalDateTime.ofInstant(Instant.parse(t1), ZONE),
                LocalDateTime.ofInstant(Instant.parse(t2), ZONE));
        assertThat(count).isEqualTo(2);
    }

    private String dataJson(String eventTime, double value) {
        return "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":" + value
                + ",\"eventTime\":\"" + eventTime + "\"}";
    }
}
