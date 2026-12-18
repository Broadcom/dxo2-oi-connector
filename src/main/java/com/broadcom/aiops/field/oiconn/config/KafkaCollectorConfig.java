package com.broadcom.aiops.field.oiconn.config;

import com.broadcom.aiops.field.utils.*;

public class KafkaCollectorConfig extends DataSourceConfig {

	public KafkaCollectorConfig( ConsumerConfig config ) throws InvalidConfigurationException {
		super( config );
	}
}
