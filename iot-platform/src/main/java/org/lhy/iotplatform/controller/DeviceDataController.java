package org.lhy.iotplatform.controller;

import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.entity.DeviceData;
import org.lhy.iotplatform.service.DeviceDataService;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

import java.util.List;

@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
public class DeviceDataController {

    private final DeviceDataService deviceDataService;   // 依赖接口，不依赖实现
    //查询接口
    @GetMapping("/{deviceId}/data")
    @RequirePerm("data:view")
    public List<DeviceData> latest(
            @PathVariable String deviceId,
            @RequestParam(required = false) String pointKey,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "100") int limit) {
        return deviceDataService.getRecentData(deviceId, pointKey, from, to, limit);
    }
}