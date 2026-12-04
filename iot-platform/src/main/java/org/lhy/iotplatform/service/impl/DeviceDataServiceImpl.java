package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.dto.DeviceDataDto;
import org.lhy.iotplatform.entity.DeviceData;
import org.lhy.iotplatform.mapper.DeviceDataMapper;
import org.lhy.iotplatform.service.DeviceDataService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JacksonException;


import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceDataServiceImpl
        extends ServiceImpl<DeviceDataMapper, DeviceData>
        implements DeviceDataService {

    private static final int BATCH_SIZE = 100;
    private static final int MAX_LIMIT = 500;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ConcurrentLinkedQueue<DeviceData> buffer = new ConcurrentLinkedQueue<>();
    private final ObjectMapper objectMapper;


    @Override
    public void onMessage(String json) {
        DeviceData data = parse(json);
        if (data != null) {
            buffer.offer(data);
        }
    }

    @Scheduled(fixedDelay = 500)
    public void flush() {
        List<DeviceData> batch = new ArrayList<>(BATCH_SIZE);
        DeviceData d;
        while (batch.size() < BATCH_SIZE && (d = buffer.poll()) != null) {
            batch.add(d);
        }
        if (!batch.isEmpty()) {
           // log.info("准备批量入库，条数：{}", batch.size());
            saveBatch(batch, BATCH_SIZE);
           // log.info("入库完成");
        }
    }

    @Override
    public List<DeviceData> getRecentData(String deviceId, Instant from, Instant to, int limit) {
        int capped = Math.min(Math.max(limit, 1), MAX_LIMIT);
        LambdaQueryWrapper<DeviceData> wrapper = new LambdaQueryWrapper<DeviceData>()
                .eq(DeviceData::getDeviceId, deviceId)
                .orderByDesc(DeviceData::getReceivedAt)
                .last("LIMIT " + capped);

        if (from != null && to != null) {
            wrapper.between(DeviceData::getReceivedAt,
                    LocalDateTime.ofInstant(from, ZONE),
                    LocalDateTime.ofInstant(to, ZONE));
        }
        return list(wrapper);
    }

    private DeviceData parse(String json) {
        try {
            DeviceDataDto dto = objectMapper.readValue(json, DeviceDataDto.class);
            DeviceData data = new DeviceData();
            data.setDeviceId(dto.getDeviceId());
            data.setMetricValue(dto.getValue());
            data.setReceivedAt(LocalDateTime.now(ZONE));
          //  log.info("解析成功，入队：{}", data);
            return data;
        } catch (JacksonException e) {
            log.error("解析设备上报JSON失败，内容：{}", json, e);
            return null;
        }
    }
}
