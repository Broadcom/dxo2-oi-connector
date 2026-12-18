package com.broadcom.aiops.field.oiconn.config;

import java.util.function.*;
import com.broadcom.aiops.field.utils.*;

public enum ConsumerType {
	REST(RestDataSourceConfig::new),
	KAFKA(KafkaCollectorConfig::new),
	FILE(DataSourceConfig::new);
	
	private final Function<ConsumerConfig, DataSourceConfig> factory;
	
	ConsumerType( Function<ConsumerConfig, DataSourceConfig> _factory ) {
		factory = _factory;
	}
	
	public DataSourceConfig create( ConsumerConfig consCfg ) {
		return factory.apply( consCfg );
	}
	
	public static DataSourceConfig createConfigObj( String consumerType, ConsumerConfig consCfg ) throws InvalidConfigurationException {
		try {
			return valueOf( consumerType.toUpperCase()).create( consCfg );
		}
		catch ( IllegalArgumentException ex ) {
			throw new InvalidConfigurationException( "Invalid consumer type - " + consumerType );
		}
	}
}
