package com.broadcom.aiops.field.oiconn.data.nass;

import java.util.*;

import com.broadcom.aiops.field.utils.Utils;

public class MetricPollConfig {
	
	Map<String,String> cfgMap;
	protected String mdrType, metricName, oiType, payloadName;
	protected int valueType;
	protected int decimals = 0;
	protected long convDiv = 1;
	private boolean isDoPoll = true;
	
	static public List<MetricPollConfig> getByAttrType( List<? extends MetricPollConfig> cfgObjects, String attrName, String matchValue ) {
		List<MetricPollConfig> retval = new ArrayList<MetricPollConfig>();
		
		for ( MetricPollConfig cfg : cfgObjects ) {
			String attrValue = cfg.getAttrValue( attrName );
			if ( attrValue != null )
				if ( attrValue.equalsIgnoreCase( matchValue ))
					retval.add( cfg );
		}
		
		return retval;
	}
	
	public MetricPollConfig( Map<String,String> map) {
		cfgMap = map;
		mdrType = map.get( "mdr_type" );
		metricName = map.get( "metric_name" );
		payloadName = map.get( "mdr_metric_name" );
		oiType = map.get( "oi_inv_type" );
		isDoPoll = Utils.parseBoolean( map.get( "do_poll" ), false );
		decimals = Utils.parseInt( map.get( "decimals"),  0 );
		valueType= Utils.parseInt( map.get( "data_value_type" ), 2 );
		convDiv = Utils.parseLong( map.get( "conv_div" ), 1 );
	}

	public String getAttrValue( String attrName ) {
		return getAttrValue( attrName, null );
	}
	
	public String getAttrValue( String attrName, String defVal ) {
		String retval = cfgMap.get( attrName );
		
		if ( retval == null )
			return defVal;
		
		return retval;
	}
	
	public String getName() { 
		return metricName;
	}
	
	public boolean doPoll() {
		return isDoPoll;
	}
	
	public String getPayloadName() {
		return ( payloadName != null ) ? payloadName : metricName;	
	}
	
	public String getKey() {
		return mdrType + ":" + payloadName;
	}
	
	public String getType() {
		return oiType;
	}
	
	public int getValueType() {
		return valueType;
	}
	
	public int getDecimals() {
		return decimals;
	}
	
    public double adjustValue( double value ) {
    	double newval;
    	// First convert to the right units
    	newval = value / convDiv;
    	
    	if ( decimals == 0 )
    		newval = Math.round( newval );
    	else
    		newval = Math.round( newval * Math.pow( 10.0, decimals ) ) / Math.pow( 10.0, decimals ); 
    	
    	return newval;
    }
	
}
