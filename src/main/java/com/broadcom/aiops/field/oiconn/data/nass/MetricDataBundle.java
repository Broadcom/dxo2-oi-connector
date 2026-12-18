package com.broadcom.aiops.field.oiconn.data.nass;

import java.util.*;
import com.fasterxml.jackson.databind.node.*;

import org.apache.logging.log4j.*;

public class MetricDataBundle {
	
	static final Logger logger = LogManager.getLogger( MetricDataBundle.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	Metric metric;
	int maxBundle, bundleSize = 0;
	String bundleName;
	MetricRepository metricRepo;
	List<MetricDataPoint> bundleData = new ArrayList<MetricDataPoint>();
	
	public MetricDataBundle( MetricRepository repo ) {
		this( repo, 1000, "" );
	}

	public MetricDataBundle( MetricRepository repo, int _bundleSize ) {
		this( repo, _bundleSize, "" );
	}
	
	public MetricDataBundle( MetricRepository repo, int _bundleSize, String _name ) {
		//metric = _metric;
		maxBundle = _bundleSize;
		metricRepo = repo;
		bundleName = "";
	}
	
	/*
	public MetricDataBundle( GeneratedMetric _metric ) {
		this( 500 );
		metric = _metric;
	}
	*/

	public void setName( String name ) {
		bundleName = name;
	}
	
	public String getName() {
		return bundleName;
	}
	
	
	public void addDataPoint( Metric metric, long epochTime, double value, long count, long interval, Double min, Double max ) {
		addDataPoint( metric, epochTime, value, count, interval, min, max, false );
	}
	
	public void addDataPoint( Metric metric, long epochTime, double value, long count, long interval, Double min, Double max, boolean zeroData ) {
		MetricDataPoint point = new MetricDataPoint( metric, epochTime, value, count, interval, min, max ); 

		if ( !zeroData )
			metric.updateLastSeen();

		addDataPoint( point, zeroData );
	}
	
	public void addDataPoint( MetricDataPoint dataPoint ) {
		addDataPoint( dataPoint, false );
	}
	
	public void addDataPoint( MetricDataPoint dataPoint, boolean zeroData ) {
		if ( bundleSize == maxBundle )
			publishBundle();
		
		if ( !zeroData ) 
			dataPoint.metric.updateLastSeen();
		else
			logger.trace( "Not updating lastseen" );
		
		bundleData.add( dataPoint );
		++bundleSize;
	}
	
	public void publishBundle() {
		logger.info( "Publishing bundle of size " + bundleData.size() );

		metricRepo.publishMetricData( bundleName, bundleData ); 
		bundleData = new ArrayList<MetricDataPoint>();
		
		bundleSize = 0;
	}
	
	public int size() {
		return bundleData.size();
	}
}
