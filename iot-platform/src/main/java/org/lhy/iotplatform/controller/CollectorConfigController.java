package org.lhy.iotplatform.controller;

import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.dto.collector.CollectorConfigResponse;
import org.lhy.iotplatform.service.CollectorConfigService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/collector")
@RequiredArgsConstructor
public class CollectorConfigController {

    private final CollectorConfigService collectorConfigService;
    //获取快照
    @GetMapping("/config")
    public CollectorConfigResponse config() {
        return collectorConfigService.getSnapshot();
    }
}
