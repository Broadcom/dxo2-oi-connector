package com.broadcom.aiops.field.oiconn.config;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

/**
 * Handles creation and parsing of collector for REST-based consumers
 * Each collector corresponds to an entry in the "collect" area in a 
 * .yml file corresponding to a particular MDR source
 * 
 * @author: Jeff Morris
 * @since: 1.0
 */

public class CollectorConfig {
	static Logger logger = LoggerFactory.getLogger(CollectorConfig.class);
	
	static final String[] reqFields = new String[] { "urlid", "mdrtype", "resultArr" };
	static final String[] filterFields = new String[] { "name", "attr" };

	// Sample
	/*
	  - collid: vcenters 
	    urlid: resources
	    mdrtype: VCenter
	    params: 
	      adapterKind: VMWARE
	      resourceKind: VMWare Adapter Instance
	    resultArr: resourceList
	    filter:
	      name: vcenters
	      attr: resourceKey.name
	*/

	String collId, urlId, mdrType, resultArrName, forEachSettingAttr, entryTag;
	
	JsonNode settings;
	JsonObject paramsObj, forEachObj;
	JsonObject addFromParent = null;
	InvFilter filter;
	
	public CollectorConfig( JsonNode _settings ) throws InvalidConfigurationException {
		settings = _settings;
		
		String missingFields = Utils.validateNotNull( (ObjectNode) settings, reqFields );
		
		if ( !missingFields.isEmpty() )
			throw new InvalidConfigurationException( "Missing " + missingFields + " in collect entry" ); 
		
		try {
			urlId = settings.get( "urlid" ).asText();
			JsonNode collIdObj = settings.get( "collid" );
			if ( collIdObj == null )
				collId = urlId;
			else
				collId = collIdObj.asText();
			mdrType = settings.get( "mdrtype" ).asText();
			resultArrName = settings.get( "resultArr" ).asText();
			entryTag = Utils.getJsonProperty( settings, "entrytag", null );
			//forEachSettingAttr = Utils.getJsonProperty( settings, "forEachSetting", null );
			forEachObj = new JsonObject( (ObjectNode) settings.get( "foreach" ));
			
			paramsObj = new JsonObject( (ObjectNode) settings.get( "params" ) );
			logger.debug( "parmsObj = " + paramsObj.toStringRaw() );
			
			JsonNode addParentNode = settings.get( "addFromParent" );
			if ( addParentNode != null )
				addFromParent = new JsonObject( (ObjectNode) addParentNode );
			
			ObjectNode filterObj = (ObjectNode) settings.get( "filter" );
			if ( filterObj != null )
				filter = new InvFilter( filterObj );
		}
		catch ( InvalidConfigurationException ex2 ) {
			throw ex2;
		}
		catch ( Exception ex ) {
			throw new InvalidConfigurationException( "Error parsing collect object ", ex );
		}
		
	}
	
	void initFilter( ConsumerConfig consCfg ) {
		if ( filter != null )
			filter.validate( consCfg );
	}
	
	public boolean matchFilter( JsonNode node ) {
		boolean retval = false;
		
		if ( filter != null ) {
			JsonObject dataObj = new JsonObject( (ObjectNode) node );
			retval = filter.checkMatch( dataObj );
		}
		else
			retval = true;  // No filter defaults to include all items
		
		return retval;
	}
	
	public JsonObject getParams() {
		return paramsObj;
	}
	
	public JsonObject getForEach() {
		return forEachObj;
	}
	
	public String getParmValue( String attr ) {
		return paramsObj.get( attr );
	}
	
	public String getMdrType() {
		return mdrType;
	}
	
	public String getCollId() {
		return collId;
	}
	
	public String getUrlId() {
		return urlId;
	}
	
	public String getOIType() {
		String retval = null;
		
		JsonNode node = settings.get( "oitype" );
		if ( node != null )
			retval = node.asText();
		
		return retval;
	}
	
	public String getForEachSettingAttr() {
		return forEachSettingAttr;
	}
	
	public String getResultsAttr() {
		return resultArrName;
	}
	
	public String getEntryTag() {
		return entryTag;
	}
	
	public JsonObject getAddFromParent() {
		return addFromParent;
	}
}
 
