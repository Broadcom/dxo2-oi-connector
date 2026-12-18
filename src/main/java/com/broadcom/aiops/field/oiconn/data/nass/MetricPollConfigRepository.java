package com.broadcom.aiops.field.oiconn.data.nass;

import java.io.*;
import java.util.*;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.oiconn.config.ConfigUtils;

public class MetricPollConfigRepository {

	static Logger logger = LogManager.getLogger( MetricPollConfigRepository.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	static private final  List<String> reqMetricAttrs = new ArrayList<String>( Arrays.asList( new String[] { "mdr_type", "metric_name", "decimals" } ));

	private String mdrName;
	private List<MetricPollConfig> allItems = new ArrayList<MetricPollConfig>();
	private Map<String,String> metricNameMap = new HashMap<String,String>();
	private Map<String,MetricPollConfig> metricPollMap = new HashMap<String,MetricPollConfig>();
	private Map<String,MetricPollConfig> itemsByKey = new HashMap<String,MetricPollConfig>();
	private Map<String,List<MetricPollConfig>> itemsByType = new HashMap<String,List<MetricPollConfig>>();
	private Map<String,Map<String,MetricPollConfig>> byTypeByNameMap = new HashMap<String,Map<String,MetricPollConfig>>();
	
	public MetricPollConfigRepository( String _mdrName ) {
		mdrName = _mdrName;
	}

	public MetricPollConfig add( MetricPollConfig item ) {
		allItems.add( item );

		metricPollMap.put( item.getPayloadName(), item );
		
		String key = item.getKey();
		if ( key == null || key.isEmpty() )
			key = item.getName();
		metricNameMap.put( key, item.getName() );		
		itemsByKey.put( key, item);
		
		// Add to by typeMap
		List<MetricPollConfig> typeList = itemsByType.get( item.mdrType );
		if ( typeList == null ) {
			typeList = new ArrayList<MetricPollConfig>();
			itemsByType.put( item.mdrType, typeList );
		}
		typeList.add( item );
		
		// Add to by type by name map
		Map<String,MetricPollConfig> map = byTypeByNameMap.get( item.mdrType );
		if ( map == null ) {
			map = new HashMap<String,MetricPollConfig>();
			byTypeByNameMap.put( item.mdrType, map );
		}
		map.put( item.getPayloadName(), item );
		
		logger.info( "Added " + key + " to " + mdrName + " Metric Poll repository" );
		
		return item;
	}
	
	public String getMetricName( String payloadName ) {
		logger.debug( "Looking up " + payloadName );
		String retval = metricNameMap.get( payloadName );
		
		return retval;
	}
	
	public MetricPollConfig get( String mdrType, String payloadName ) {
		return itemsByKey.get( mdrType + ":" + payloadName );
	}
	
	public List<MetricPollConfig> getByType( String mdrType ) {
		return itemsByType.get( mdrType );
	}
	
	public Map<String,MetricPollConfig> getByTypNameMap( String mdrType ) {
		return byTypeByNameMap.get( mdrType );
	}
	
	private MetricPollConfig createPollConfig( Map<String,String> map ) {
		return new MetricPollConfig( map );
	}
	
	public void loadMetricConfig( String fileName ) throws IOException, InvalidConfigurationException {
	
		// Find the configfile
		File configFile = ConfigUtils.locateConfigFile( fileName );
		if ( configFile == null ) {
			throw new InvalidConfigurationException( "Unable to locate file " + fileName );
		}

		logger.info( "Loading metric metadata configuration from " + configFile.getCanonicalPath() );
		
		CsvReader reader = new CsvReader( configFile );
		
		// Validate Columns
		String missingCols = reader.validateColumns( reqMetricAttrs );
		if ( missingCols.length() > 0 ) 
			throw new InvalidConfigurationException( fileName + " missing columns: " + missingCols + " - Unable to initialize " + mdrName + " poller" );
		
		List<Map<String,String>> metricList = reader.readAll();
		
		logger.debug( "Metric Config" );
		StringBuffer toPoll = new StringBuffer(), toSkip = new StringBuffer();
		for ( Map<String,String> map : metricList ) {
			MetricPollConfig cfg = createPollConfig( map );
			String payloadName = cfg.getPayloadName();
			String metricName = cfg.metricName;
			//logger.debug( "Payload name = " + cfg.getPayloadName() );
			if ( cfg.doPoll() ) {
				if ( payloadName == null || metricName == null ) 
					throw new InvalidConfigurationException( "Metric Poll List: 'mdr_metric_name' and 'metric_name' cannot be empty if 'do_poll' is yes" );
				this.add( cfg );
				toPoll.append( " " + payloadName );
			}
			else {
				toSkip.append( " " + payloadName );
			}
		}
		logger.info( "Metrics to poll :" + toPoll.toString() );
		logger.info( "Metrics skipped: " + toSkip.toString() );
	}
	
}
