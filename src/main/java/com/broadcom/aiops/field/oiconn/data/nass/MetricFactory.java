package com.broadcom.aiops.field.oiconn.data.nass;

import java.util.*;

public class MetricFactory {

	private static final MetricFactory instance = new MetricFactory();
	
	private MetricFactory() {
	}

	public static MetricFactory getInstance() {
		return instance;
	}
	
	public Metric createMetric( String sourceName, String attributeName, int valueType, Map<String,String> attributes, InventoryItem invItem ) {
		return createMetric( sourceName, attributeName, valueType, attributes, invItem, false );
	}
	
	public Metric createMetric( String sourceName, String attributeName, int valueType, Map<String,String> attributes, InventoryItem invItem, boolean isSimulated ) {
		//if ( invItem == null )
		/*
		if ( isSimulated )
			return new GeneratedMetric( sourceName, attributeName, valueType, attributes, invItem );
		else
		*/
			return new Metric( sourceName, attributeName, valueType, attributes );
	}
}
