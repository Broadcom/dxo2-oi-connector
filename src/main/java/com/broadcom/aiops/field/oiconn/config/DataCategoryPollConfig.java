package com.broadcom.aiops.field.oiconn.config;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.*;

public class DataCategoryPollConfig {
	static Logger logger = LoggerFactory.getLogger(DataCategoryPollConfig.class);

	private DataCategory dataCat;
	private JsonObject settings;
	private int pollIntervalSecs;
	private double ttlDays = 28;
	private InvFilterSet filterSet;

	public DataCategoryPollConfig( DataCategory _dataCat, ObjectNode _settings ) throws InvalidConfigurationException {
		dataCat = _dataCat;
		settings = new JsonObject( _settings );
		filterSet = InvFilterSet.parse( settings );

		pollIntervalSecs = 3600;
		
		// pollIntervalSecs
		Integer minsCfg = settings.getAsInt( "pollinterval_mins" );
		if ( minsCfg != null )
			pollIntervalSecs = minsCfg * 60;
		else {
			Integer secsCfg = settings.getAsInt( "pollinterval_secs" );
			if ( secsCfg != null )
				pollIntervalSecs = secsCfg;
		}
		
		// ttlDays
		if ( settings.getAsDouble( "ttl_days" ) != null ) 
			ttlDays =  settings.getAsDouble( "ttl_days" );
		else if ( settings.getAsInt( "ttl_mins" ) != null )
			ttlDays = ( settings.getAsInt( "ttl_mins" )) / 60.0 / 24.0;

		logger.debug( "pollIntervalSecs: " + pollIntervalSecs + ", ttlDays: " + ttlDays );
	}
	
	public DataCategory getCategory() {
		return dataCat;
	}
	
	public int getPollIntervalSecs() {
		return pollIntervalSecs;
	}
	
	public double getTtl() {
		return ttlDays;
	}
	
	public boolean isEnabled() {
		return settings.getAsBool( "enabled", false );
	}
	
	public JsonObject getSettings() {
		return settings;
	}

	public InvFilterSet getFilterSet() {
		return filterSet;
	}
}
 
