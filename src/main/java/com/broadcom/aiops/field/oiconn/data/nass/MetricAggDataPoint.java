package com.broadcom.aiops.field.oiconn.data.nass;

import org.apache.logging.log4j.*;

public class MetricAggDataPoint {

	static Logger logger = LogManager.getLogger( MetricAggDataPoint.class );
	
	Metric metric;
	double min, max, value, sum;
	int decimals = 0, count;
	AggType aggType = AggType.AVG;
	
	public enum AggType {
		SUM, AVG, COUNT, MIN, MAX
	}
	
	public MetricAggDataPoint( Metric _metric, AggType _aggType ) {
		metric = _metric;
		logger.debug( "Creating MetricAggDataPoint for " + metric.getMetricID() );
		if ( _aggType != null )
			aggType = _aggType;
		clearDataPoint();
	}
	
	public MetricAggDataPoint( Metric _metric, int dec, AggType _aggType ) {
		this( _metric, _aggType );
		decimals = dec;
	}

	public void clearDataPoint() {
		logger.debug( "Metric " + metric.getMetricID() + " - clearing aggregated data" );
		value = sum = min = max = 0.0;
		count = 0;
	}
	
	public void recordMetric( MetricDataBundle bundle, long timestamp, int interval ) {
		value = ( value * Math.pow( 10.0, decimals ) ) / Math.pow( 10.0, decimals );
		bundle.addDataPoint( metric, timestamp, value, count, interval, min, max ); 
	}
	
	public double getValueAndClear() {
		double retval = value;
		clearDataPoint();
		
		return retval;
	}
	
	public double getValue() {
		return value;
	}
	
	public void addDataPoint( double newval ) {
		++count;
		sum += newval;

		if ( count == 1 )
			max = min = newval;
		else {
			if ( newval < min )
				min = newval;
			if ( newval > max )
				max = newval;
		}
		
		switch( aggType ) {
			case AVG:
				value = sum / count;
				break;
			case SUM:
				value = sum;
			case MIN:
				value = min;
				break;
			case MAX:
				value = max;
				break;
			case COUNT:
				value = count;
				break;
		}
	}
	
}
