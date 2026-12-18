package com.broadcom.aiops.field.oiconn.data.nass;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Map;
import java.util.Random;
import java.util.TimeZone;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.broadcom.aiops.field.utils.OIUtils;
import com.broadcom.aiops.field.oiconn.connect.*;
import com.broadcom.aiops.field.oiconn.data.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class Metric {
	
	static Logger logger = LogManager.getLogger( Metric.class );
	protected static JsonNodeFactory nf = JsonNodeFactory.instance;	
	
	MetricPollConfig pollConfig;
	
	protected String sourceName;
	protected String sourceID;
	
	protected String metricName;
	protected String metricID;
	
	protected int metricValueType = 1;
	
	Map<String,String> attributes;
	
	long lastSeen = -1;    // Last time we saw this metric during a polling cycle
	boolean hadData = false;   // Set during the polling cycle by the metric processor(s) - At end of cycle we update lastSen and report zeros accordingly

	public Metric ( String _sourceName, String _metricName, int valueType, Map<String,String> _attributes ) {
		sourceName = _sourceName;
		metricName = _metricName;
		attributes = _attributes;
		metricValueType = valueType;
		
		//registerMetric();
	}
	
	public String getMetricID() {
		return metricID;
	}
	
	public String getMetricName() {
		return metricName;
	}
	
	public void setPollConfig( MetricPollConfig cfg ) {
		pollConfig = cfg;
	}
	
	public void setValueType( int type ) {
		metricValueType = type;
	}
	
	public void setValueType( String type ) {
		metricValueType = Integer.parseInt( type );
	}
	
	public MetricPollConfig getPollConfig() {
		return pollConfig;
	}
	
	public void updateLastSeen() {
		lastSeen = System.currentTimeMillis();
		logger.trace( "Metric " + metricName + " last seen at " + new java.util.Date( lastSeen ) );
		hadData = true;
	}
	
	ObjectNode getRegJson() {
		ObjectNode metricObj = nf.objectNode();
		
		metricObj.put( "type", metricValueType );
		metricObj.put( "sourceName", sourceName );
		metricObj.put( "attributeName", metricName );
		
		ObjectNode attrs = nf.objectNode();
		for ( String key : attributes.keySet() ) 
			if ( key.equals( "external_ids" )) {
				String idval = attributes.get( key );
				ArrayNode extidObj = nf.arrayNode();
				extidObj.add( idval );
				attrs.set( "external_ids", extidObj );
			}
			else if ( !key.equals( "type" ))
				attrs.put( key, attributes.get( key ));
		
		metricObj.set( "attributes", attrs );

		return metricObj;
	}
	
	public MetricDataPoint getZeroPoint( long interval ) {
		MetricDataPoint point = new MetricDataPoint( this, System.currentTimeMillis() / 1000, 0, 0, interval, 0.0, 0.0 );
		
		return point;
	}

}
