package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.collector.CollectorConfigResponse;

public interface CollectorConfigService {

    CollectorConfigResponse getSnapshot();
}
