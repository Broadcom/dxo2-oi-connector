package com.broadcom.aiops.field.oiconn.data.nass;

import java.util.*;
import java.util.concurrent.*;

import org.apache.logging.log4j.ThreadContext;
import org.slf4j.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.oiconn.OIIntegrator;
import com.broadcom.aiops.field.oiconn.connect.TASConnection;
import com.broadcom.aiops.field.oiconn.data.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;

public class MetricRepository {

	static Logger logger = LoggerFactory.getLogger( MetricRepository.class );
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	private Logger metricLogger, regLogger;
	
	private Map<String,Metric> allMetricsById = new ConcurrentHashMap<String,Metric>();
	private Map<String,Metric> allMetricsByName = new ConcurrentHashMap<String,Metric>();
	private Map<String,String> nassSourcesByName = new ConcurrentHashMap<String,String>();
	//private List<Metric> allMetrics = new ArrayList<Metric>();
	
	private MetricFactory mf = MetricFactory.getInstance();
	
	private boolean logMetaData, logMetrics, postOk, postData;
	private int autoZeroDurationMins = 360;
	
	public MetricRepository( String consumerId, boolean _logMeta, boolean _logMetrics, boolean _postData ) {
		logMetaData = _logMeta;
		logMetrics = _logMetrics;
		postOk = OIIntegrator.getInstance().getConfig().isPostOk();
		postData = _postData;
		logger.debug( "postok = " + postOk + ", postData = " + postData );
		logger.debug( "consumerid = " + consumerId );
		
		ThreadContext.put( "consumerid", consumerId );
		if ( logMetrics ) {
			metricLogger = LoggerFactory.getLogger( "metrics." + consumerId );
			metricLogger.info( "Metric logger initialized for consumer " + consumerId + "\n"  );
			logger.info( "Metric logger initialized for consumer " + consumerId );
		}
		
		if ( logMetaData ) {
			regLogger = LoggerFactory.getLogger( "metricreg." + consumerId );
			regLogger.info( "Metric registration logger initialized for consumer " + consumerId + "\n" );
			logger.info( "Metric registration logger initialized for consumer " + consumerId );
		}
			 
	}
	
	public Metric getById( String id) {
		return allMetricsById.get( id );
	}
	
	public Metric getByName( String sourceName, String attributeName ) {
		logger.debug( "Searching for '" + sourceName +"," + attributeName + " in repo of size " + allMetricsByName.size() );
		return allMetricsByName.get( sourceName + "|" + attributeName );
	}
	
	public Metric getByName( String sourceName, String attributeName, int valueType, Map<String,String> attributes ) {
		return getByName( sourceName, attributeName, valueType, attributes, null );
	}
	
	public Metric getByName( String sourceName, String attributeName, int valueType, Map<String,String> attributes, InventoryItem item ) {
		return getByName( sourceName, attributeName, valueType, attributes, item, false );
	}
		
	public Metric getByName( String sourceName, String attributeName, int valueType, Map<String,String> attributes, InventoryItem item, boolean isGenerated ) {
		Metric metric = getByName( sourceName, attributeName );
		
		if ( metric == null ) {    // Create if not found
			metric = mf.createMetric(sourceName, attributeName, valueType, attributes, item, isGenerated);
			addMetric( metric );
		}	
		else {
			logger.debug( "Found metric " + sourceName + "|" + attributeName + " in repo" );
		}
			
		return metric;
	}
	
	public Metric create( PolledInvItem item, MetricPollConfig pollConfig ) {
		Metric metric = null;

		TASVertex vertex = item.getVertex();
		
		if ( vertex == null ) {
			logger.debug( "Unable to create metric - vertex is null" );
		}
		
		String mdrName = item.getMdrName();
		String mdrType = item.getMdrType();
		String itemName = item.getName();
		
		String sourceName = "SuperDomain|OIACC_" + mdrName + "|" + mdrType + "|" + itemName;
		
		String metricName = pollConfig.getName();
		String metricType = pollConfig.getAttrValue( "metric_type" );
		String metricSubType = pollConfig.getAttrValue( "metric_subtype" );
		
		String attributeName = metricType + ( metricSubType != null ? "|" + metricSubType : "" ) + ":" + metricName;
		
		
		// Build metadata attributes
		Map<String,String> attrMap = new HashMap<String,String>();

		attrMap.put( "product", mdrName );
		attrMap.put( "metric_name", metricName );
		attrMap.put( "metric_unit", pollConfig.getAttrValue( "metric_unit") );
		attrMap.put( "type", pollConfig.getAttrValue( "data_value_type" ) );
		attrMap.put( "host", item.getName() );

		if ( metricType != null && metricSubType != null ) {
			attrMap.put( "metric_type", metricType );
			attrMap.put( "configuration_item", metricSubType );
		}
		
		attrMap.put( "external_ids", vertex.getId() );

		metric = getByName( sourceName, attributeName, pollConfig.getValueType() ,attrMap );
		//logger.debug( "Created metric: " + sourceName + " - " + metricName );
		metric.setPollConfig( pollConfig );
		
		// Add metric to inventory item
		item.addMetric( pollConfig.getPayloadName(), metric );

		return metric;
	}
	
	public Metric addMetric( Metric metric ) {
		//allMetrics.add( metric );   //2025-01-10 - This shouldn't be needed and can cause a memory leak - create getAllMetrics method and use HashMap
		
		String fullName = metric.sourceName + "|" + metric.metricName;
		allMetricsByName.put( fullName,  metric );
		logger.info( "Added " + fullName + " to repo" );

		String id = metric.metricID;
		if ( id != null )
			allMetricsById.put( id, metric);
		
		return metric;
	}
	
	public Metric addMetric( String id, Metric metric ) {
		allMetricsById.put( id, metric );
		
		return metric;
	}	
	
	public long getMetricCount() { 
		return allMetricsByName.size();
	}
	
	public void registerMetrics( Collection<Metric> metrics ) {
		int bundleSize = 100;
		
		ArrayNode metricsArr = nf.arrayNode();	

		logger.info( "Processing " + metrics.size() + " metrics for registration" );

		
		int bundleCnt = 0;
		Iterator<Metric> iter = metrics.iterator();
		while( iter.hasNext() ) {
			++bundleCnt;
			Metric metric = iter.next();
			ObjectNode metricObj = metric.getRegJson();  // Generate metric registration json
			
			logger.debug( "Adding metric " + metric.sourceName + " - " + metric.metricName + " to registration bundle" );
			metricsArr.add( metricObj );
			if ( postOk ) {
				if ( bundleCnt % bundleSize == 0 ) {
					processRegBundle( metricsArr );
					metricsArr = nf.arrayNode();
				}
			}
			else {
				String metricID = OIUtils.getNextMetricId();
				logger.debug( "Sample metricID generated - " + metricID + " for " + metric.sourceName + " - " + metric.metricName );
				metric.metricID = metricID;
				addMetric( metricID, metric );
			}
		}
		
		if ( bundleCnt > 0 && postOk)  {
			processRegBundle( metricsArr );
		}
		else {		// Log the bundle to output folder for inspection
			if ( bundleCnt > 0 && logMetaData )
				//Utils.writeJson( metricsArr, "logs/sampleMetricRegBundle_" + System.currentTimeMillis() + ".json" );
				regLogger.info( Utils.getPrettyJson(metricsArr) );
		}
		
	}
		
	boolean processRegBundle( ArrayNode metricsArr ) {
		boolean success = true;
		String metricID, sourceID;
		ObjectNode doc = nf.objectNode();
	
		doc.set( "metrics", metricsArr );
		
		TASConnection tasconn = OIIntegrator.getInstance().getTASConn();
		
		logger.info( "Processing registration for bundle of size " + metricsArr.size() );
		
		if ( logMetaData )
			//Utils.writeJson( doc, "logs/metricRegBundle_" + System.currentTimeMillis() + ".json" );
			regLogger.info( Utils.getPrettyJson( doc ) );

				
		if ( postOk ) {
			success = tasconn.callAPI( "/metadata/registerMetric", doc.toString(), false );
			if ( !success )
				logger.error( "NASS Metric Store failed, status = " + tasconn.getRespStatus() );			
			
			JsonNode response = tasconn.getResponseAsJson();

			// Process registration results - update metric IDs and sources
			ArrayNode pubMetricsArr = (ArrayNode) response.get( "metrics" );
			if ( pubMetricsArr == null ) {
				logger.error( "No metric registrations returned" );
				logger.error( tasconn.getResponse() );
				return false;
			}
			else
				logger.debug( tasconn.getResponse() );
			
			logger.info( pubMetricsArr.size() + " metrics registered" );
			
			int goodCnt = 0, errCnt = 0;
			for ( Object o : pubMetricsArr ) {
				ObjectNode node = (ObjectNode) o;
				
				try {
					String sourceName = node.get( "sourceName" ).asText();
					String metricName = node.get( "attributeName").asText();
					Metric metric = getByName( sourceName, metricName );
					if ( metric == null ) {
						++errCnt;
						logger.warn( "Metric: " + sourceName + " - " + metricName + " not found in repo" );
					}
					else {
						String metricId = node.get( "id" ).asText();
						metric.metricID = metricId;
						addMetric( metricId, metric );
						logger.debug( "Registered Metric " + metricId + " : " + sourceName + " - " + metricName );
						if ( logMetaData ) 
							regLogger.info( "Registered Metric " + metricId + " : " + sourceName + " - " + metricName );
						++goodCnt;
					}
				}
				catch ( Exception ex ) {
					++errCnt;
				}
			}

			logger.info( goodCnt + " registrations processed successfully, " + errCnt + " errors" );
			
			//TODO Process sources if needed
		}
		else {
			logger.warn( "postok = false. Nothing published" );
	
		}
		
		return success;
	}

	public void publishMetricData( String bundleName, List<MetricDataPoint> metricData ) {
		
		TASConnection tasconn = OIIntegrator.getInstance().getTASConn();

		// First get a list of metrics that need registration
		Set<Metric> needRegList = new HashSet<Metric>();
		
		for ( MetricDataPoint dataPoint : metricData ) 
			if ( dataPoint.metric.metricID == null )
				needRegList.add( dataPoint.metric );

		// Now register unregistered metrics
		logger.info( needRegList.size() + " need registration" );
		registerMetrics( needRegList );
		
		// Now create ArrayObj for data points since all metrics should have IDs
		ArrayNode bundleArrObj = nf.arrayNode();
		for ( MetricDataPoint dataPoint : metricData )
			bundleArrObj.add( dataPoint.getJson() );
		
		// Publish to OI
		ObjectNode publishData = nf.objectNode();
		publishData.set( "values", bundleArrObj );
		
		logger.info( "Publishing " + bundleArrObj.size() + " data points to NASS" );
		//logger.trace( "Publishing " + publishData.toString() );
		
		String metricPayload = publishData.toPrettyString();
		if ( logMetrics ) {
			//String fileName = "metrics_" + bundleName + "_" + System.currentTimeMillis() + ".json";
			//logger.debug( "Saving payload to " + fileName );
			//Utils.writeJson( publishData, fileName );
			metricLogger.info( metricPayload );
		}

		if ( postOk && postData ) {
			boolean success = tasconn.callAPI( "/nass/metricValue/store", metricPayload, false );
			if ( !success ) {
				logger.error( "NASS Metric Store failed, status = " + tasconn.getRespStatus() );
				logger.debug( "Response : " + tasconn.getResponse() );
			}
		
		}
		else
			logger.warn( "postdata = false. Nothing published" );
		
	}
	
	/*
	 * Returns a list of metrics that need zeros posted based on had data and lastseen being not past the historical threshold
	 */
	public List<Metric> getMetricsMissingData() {
		List<Metric> needZeros = new ArrayList<Metric>();
		
		Collection<Metric> allMetrics = allMetricsByName.values();
		
		int missing = 0, expired = 0, needsZero = 0, newmet = 0;
		int totalMetrics = allMetrics.size();
		
		for ( Metric metric : allMetrics) {
			if ( metric.hadData ) 
				metric.hadData = false;
			else {
				if ( metric.lastSeen != -1 ) {  // Don't do anything for registered metrics which have never been seen
					++missing;
					long delta = System.currentTimeMillis() - metric.lastSeen;
					logger.trace( metric.metricName + ": lastSeen = " + metric.lastSeen + ", delta = " + delta );
					if ( delta <= autoZeroDurationMins * 60000 ) {
						needZeros.add( metric );
						++needsZero;
					}
					else
						++expired;
				}
				else
					++newmet;
					
			}
		}
		
		logger.info( totalMetrics + " total metrics - " + missing + " metrics not reported, " + expired + " expired, " + needsZero + " posting zero, " + newmet + " new metrics" );
		
		return needZeros;
	}
	
	public void publishZeroData( long interval ) {
		MetricDataBundle bundle = new MetricDataBundle(this, 500);
		
		List<Metric> metrics = getMetricsMissingData();
		logger.trace( "Publishing zeros for " + metrics.size() + " metrics" );
		
		for ( Metric metric : getMetricsMissingData() ) {
			MetricDataPoint point = metric.getZeroPoint( interval );
			bundle.addDataPoint( point, true );
		}
		
		if ( bundle.size() > 0 )
			bundle.publishBundle();
	}
}
