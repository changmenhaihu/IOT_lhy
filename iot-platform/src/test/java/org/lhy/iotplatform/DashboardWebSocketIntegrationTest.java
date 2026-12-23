package org.lhy.iotplatform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.dto.control.PointControlResponse;
import org.lhy.iotplatform.dto.management.CollectionTaskRequest;
import org.lhy.iotplatform.dto.management.DeviceCreateRequest;
import org.lhy.iotplatform.dto.management.DevicePointCreateRequest;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.service.DeviceCommandService;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.lhy.iotplatform.service.impl.DeviceDataServiceImpl;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 真实 WebSocket 端到端验证：握手鉴权、首帧认证、订阅过滤与三类业务消息推送。
 * <p>屏蔽 MQTT 订阅端，避免与共享上下文使用同一 clientId 互相踢线；
 * 业务入口直接调用服务方法，与 MQTT 回调走的是同一条链路。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "iot.mqtt.publisher-client-id-prefix=iot-platform-ws-pub-",
        "iot.websocket.auth-timeout-ms=1500"
})
class DashboardWebSocketIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long AWAIT_MS = 8000;

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DeviceDataServiceImpl deviceDataService;
    @Autowired
    private DeviceStatusService deviceStatusService;
    @Autowired
    private DeviceCommandService deviceCommandService;
    @Autowired
    private DeviceManagementService deviceManagementService;
    @Autowired
    private ServletContext servletContext;

    @MockBean
    private DataSubscriber dataSubscriber;

    private final List<String> createdDeviceIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<WebSocketSession> openedSessions = new ArrayList<>();

    @AfterEach
    void cleanup() throws Exception {
        for (WebSocketSession session : openedSessions) {
            if (session.isOpen()) {
                session.close();
            }
        }
        openedSessions.clear();
        for (String deviceId : createdDeviceIds) {
            jdbcTemplate.update("DELETE FROM device_command WHERE device_id = ?", deviceId);
            jdbcTemplate.update("DELETE FROM device_data WHERE device_id = ?", deviceId);
            jdbcTemplate.update("DELETE FROM device_status_history WHERE device_id = ?", deviceId);
            try {
                deviceManagementService.deleteDevice(deviceId, true);
            } catch (Exception ignored) {
                // 已清理
            }
        }
        createdDeviceIds.clear();
        String adminToken = login("admin", "admin123");
        for (Long userId : createdUserIds) {
            exchange(adminToken, HttpMethod.DELETE, "/api/users/" + userId, null);
        }
        createdUserIds.clear();
    }

    @Test
    void containerLimitsAreApplied() {
        ServerContainer container =
                (ServerContainer) servletContext.getAttribute(ServerContainer.class.getName());

        assertThat(container).isNotNull();
        assertThat(container.getDefaultMaxSessionIdleTimeout()).isEqualTo(120000L);
        assertThat(container.getDefaultMaxTextMessageBufferSize()).isEqualTo(8192L);
    }

    @Test
    void invalidTokenIsRejectedAtHandshake() {
        assertThatThrownBy(() -> connect("?token=not-a-valid-token", new CollectingHandler()))
                .isInstanceOf(ExecutionException.class);
    }

    @Test
    void accountWithoutDashboardPermissionIsRejectedWith403() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = "ws-none-" + UUID.randomUUID().toString().substring(0, 8);
        JsonNode created = exchange(adminToken, HttpMethod.POST, "/api/users",
                Map.of("username", username, "password", "Ws123456", "nickname", "无权限账号"));
        createdUserIds.add(created.get("id").asLong());
        String token = login(username, "Ws123456");

        assertThatThrownBy(() -> connect("?token=" + token, new CollectingHandler()))
                .isInstanceOf(ExecutionException.class);
    }

    @Test
    void queryTokenConnectsAndReceivesWelcome() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        WebSocketSession session = connect("?token=" + login("admin", "admin123"), handler);

        JsonNode welcome = handler.awaitType("welcome", AWAIT_MS);
        assertThat(welcome.get("payload").get("username").asText()).isEqualTo("admin");
        assertThat(welcome.get("payload").get("allowedTopics")).hasSize(3);
        assertThat(session.isOpen()).isTrue();
    }

    @Test
    void firstFrameAuthConnectsAndReceivesWelcome() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        WebSocketSession session = connect("", handler);
        assertThat(handler.frames).isEmpty();

        session.sendMessage(new TextMessage(objectMapper.writeValueAsString(
                Map.of("type", "auth", "token", login("admin", "admin123")))));

        assertThat(handler.awaitType("welcome", AWAIT_MS).get("payload").get("username").asText())
                .isEqualTo("admin");
    }

    @Test
    void unauthenticatedSessionIsClosedAfterTimeout() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        connect("", handler);

        assertThat(handler.closedLatch.await(AWAIT_MS, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(handler.closeStatus.getCode()).isEqualTo(4002);
    }

    @Test
    void receivesRealtimeDataAfterIngest() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        WebSocketSession session = connect("?token=" + login("admin", "admin123"), handler);
        handler.awaitType("welcome", AWAIT_MS);

        String eventTime = "2026-12-22T12:00:00.000Z";
        deviceDataService.onMessage("sim-01", dataJson("sim-01", "value", eventTime, 42.5));
        deviceDataService.flush();

        JsonNode data = handler.awaitType("data", AWAIT_MS);
        JsonNode payload = data.get("payload");
        assertThat(payload.get("deviceId").asText()).isEqualTo("sim-01");
        assertThat(payload.get("items")).hasSize(1);
        JsonNode item = payload.get("items").get(0);
        assertThat(item.get("pointKey").asText()).isEqualTo("value");
        assertThat(item.get("value").asDouble()).isEqualTo(42.5);
        assertThat(session.isOpen()).isTrue();
    }

    @Test
    void deviceSubscriptionFiltersOutOtherDevices() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        WebSocketSession session = connect("?token=" + login("admin", "admin123"), handler);
        handler.awaitType("welcome", AWAIT_MS);
        String watched = createDevice();
        String other = createDevice();
        session.sendMessage(new TextMessage(objectMapper.writeValueAsString(
                Map.of("type", "subscribe", "deviceIds", List.of(watched), "types", List.of("data")))));
        handler.awaitType("subscribed", AWAIT_MS);

        deviceDataService.onMessage(other, dataJson(other, "p1", "2026-12-22T12:01:00.000Z", 1.0));
        deviceDataService.flush();
        assertThat(handler.pollType("data", 1200)).isNull();

        deviceDataService.onMessage(watched, dataJson(watched, "p1", "2026-12-22T12:02:00.000Z", 2.0));
        deviceDataService.flush();
        JsonNode data = handler.awaitType("data", AWAIT_MS);
        assertThat(data.get("payload").get("deviceId").asText()).isEqualTo(watched);
    }

    @Test
    void receivesDeviceStatusFlip() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        WebSocketSession session = connect("?token=" + login("admin", "admin123"), handler);
        handler.awaitType("welcome", AWAIT_MS);
        String deviceId = createDevice();
        session.sendMessage(new TextMessage(objectMapper.writeValueAsString(
                Map.of("type", "subscribe", "deviceIds", List.of(deviceId),
                        "types", List.of("device_status")))));
        handler.awaitType("subscribed", AWAIT_MS);

        LocalDateTime now = LocalDateTime.now(ZONE);
        deviceStatusService.applyHeartbeats(List.of(
                new HeartbeatUpdate(deviceId, "col-ws", true, now, now)));

        JsonNode status = handler.awaitType("device_status", AWAIT_MS);
        assertThat(status.get("payload").get("deviceId").asText()).isEqualTo(deviceId);
        assertThat(status.get("payload").get("online").asBoolean()).isTrue();
    }

    @Test
    void receivesCommandStatusOnSendAndAck() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        WebSocketSession session = connect("?token=" + login("admin", "admin123"), handler);
        handler.awaitType("welcome", AWAIT_MS);
        String deviceId = setupWritableDevice();
        session.sendMessage(new TextMessage(objectMapper.writeValueAsString(
                Map.of("type", "subscribe", "deviceIds", List.of(deviceId),
                        "types", List.of("command_status")))));
        handler.awaitType("subscribed", AWAIT_MS);

        PointControlResponse sent = deviceCommandService.sendCommand(deviceId, "p1", BigDecimal.valueOf(7));
        JsonNode sentFrame = handler.awaitType("command_status", AWAIT_MS);
        assertThat(sentFrame.get("payload").get("commandId").asText()).isEqualTo(sent.commandId());
        assertThat(sentFrame.get("payload").get("status").asText()).isEqualTo("SENT");

        deviceCommandService.applyAck(new CommandAckEvent(sent.commandId(), deviceId, "SUCCESS",
                null, null, false, 1, "col-ws", LocalDateTime.now(ZONE)));
        JsonNode ackFrame = handler.awaitType("command_status", AWAIT_MS);
        assertThat(ackFrame.get("payload").get("status").asText()).isEqualTo("SUCCESS");
    }

    @Test
    void unknownTopicSubscriptionReturnsError() throws Exception {
        CollectingHandler handler = new CollectingHandler();
        WebSocketSession session = connect("?token=" + login("admin", "admin123"), handler);
        handler.awaitType("welcome", AWAIT_MS);

        session.sendMessage(new TextMessage(objectMapper.writeValueAsString(
                Map.of("type", "subscribe", "types", List.of("nope")))));

        JsonNode error = handler.awaitType("error", AWAIT_MS);
        assertThat(error.get("payload").get("code").asText()).isEqualTo("BAD_SUBSCRIPTION");
    }

    private WebSocketSession connect(String query, CollectingHandler handler) throws Exception {
        WebSocketSession session = new StandardWebSocketClient()
                .execute(handler, "ws://localhost:" + port + "/ws/dashboard" + query)
                .get(15, TimeUnit.SECONDS);
        openedSessions.add(session);
        return session;
    }

    private String createDevice() {
        String deviceId = "ws-" + UUID.randomUUID().toString().substring(0, 8);
        deviceManagementService.createDevice(new DeviceCreateRequest(
                deviceId, "看板测试设备", "MODBUS_TCP", "127.0.0.1", 502, 1, true, null));
        createdDeviceIds.add(deviceId);
        deviceManagementService.createPoint(deviceId, new DevicePointCreateRequest(
                "p1", "点位-p1", 0, 1, "UINT16", "ABCD",
                BigDecimal.ONE, BigDecimal.ZERO, null, false, true));
        return deviceId;
    }

    private String setupWritableDevice() {
        String deviceId = "ws-" + UUID.randomUUID().toString().substring(0, 8);
        deviceManagementService.createDevice(new DeviceCreateRequest(
                deviceId, "看板指令设备", "MODBUS_TCP", "127.0.0.1", 502, 1, true, null));
        createdDeviceIds.add(deviceId);
        deviceManagementService.createPoint(deviceId, new DevicePointCreateRequest(
                "p1", "点位-p1", 0, 1, "UINT16", "ABCD",
                BigDecimal.ONE, BigDecimal.ZERO, null, true, true));
        deviceManagementService.createTask(deviceId, new CollectionTaskRequest(
                "task-" + UUID.randomUUID().toString().substring(0, 8), 0, 10, 1000, true, null));
        return deviceId;
    }

    private String dataJson(String deviceId, String pointKey, String eventTime, double value) {
        return "{\"deviceId\":\"" + deviceId + "\",\"pointKey\":\"" + pointKey + "\",\"value\":" + value
                + ",\"eventTime\":\"" + eventTime + "\"}";
    }

    private String login(String username, String password) {
        ResponseEntity<JsonNode> response = restTemplate.postForEntity("/api/auth/login",
                Map.of("username", username, "password", password), JsonNode.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        return unwrap(response.getBody()).get("token").asText();
    }

    private JsonNode exchange(String token, HttpMethod method, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<JsonNode> response = restTemplate.exchange(path, method,
                new HttpEntity<>(body, headers), JsonNode.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        return unwrap(response.getBody());
    }

    private JsonNode unwrap(JsonNode root) {
        if (root != null && root.isObject() && root.path("code").asInt(-1) == 0 && root.has("data")) {
            return root.get("data");
        }
        return root;
    }

    /**
     * 收集下行帧与关闭状态，供断言按类型等待。
     */
    private static final class CollectingHandler extends TextWebSocketHandler {

        private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        private final CountDownLatch closedLatch = new CountDownLatch(1);
        private volatile CloseStatus closeStatus;

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            frames.add(message.getPayload());
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            closeStatus = status;
            closedLatch.countDown();
        }

        private JsonNode awaitType(String type, long timeoutMs) throws Exception {
            JsonNode node = pollType(type, timeoutMs);
            assertThat(node).as("等待 %s 帧超时", type).isNotNull();
            return node;
        }

        private JsonNode pollType(String type, long timeoutMs) throws Exception {
            long deadline = System.currentTimeMillis() + timeoutMs;
            ObjectMapper mapper = new ObjectMapper();
            while (System.currentTimeMillis() < deadline) {
                String payload = frames.poll(200, TimeUnit.MILLISECONDS);
                if (payload == null) {
                    continue;
                }
                JsonNode node = mapper.readTree(payload);
                if (type.equals(node.path("type").asText())) {
                    return node;
                }
            }
            return null;
        }
    }
}