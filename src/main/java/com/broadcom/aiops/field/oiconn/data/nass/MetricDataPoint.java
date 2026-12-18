package com.broadcom.aiops.field.oiconn.data.nass;

import org.apache.logging.log4j.*;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

public class MetricDataPoint {

	static JsonNodeFactory nf = JsonNodeFactory.instance;
	static Logger logger = LogManager.getLogger( MetricDataPoint.class );
	
	Metric metric;
	long epochTime, count, interval;
	double value, min, max;
	
    public MetricDataPoint( Metric _metric, long _epochTime, double _value, long _count, long _interval, Double _min, Double _max ) {		
    	metric = _metric;
    	epochTime = _epochTime;
    	value = _value;
    	count = _count;
    	interval = _interval;
    	min = _min;
    	max = _max;
    }

    public ArrayNode getJson() {
		ArrayNode dataPointArr = nf.arrayNode();

		dataPointArr.add( metric.getMetricID() );
		dataPointArr.add( epochTime );
		dataPointArr.add( min );
		dataPointArr.add( max );
		dataPointArr.add( value );
		dataPointArr.add( count );
		dataPointArr.add( interval );
		
		logger.trace( "Adding data point " + dataPointArr.toString() );

		return dataPointArr;
    }
}
