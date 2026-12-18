package com.broadcom.aiops.field.oiconn.rest;

import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.BlockingQueue;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.DataCategory;
import com.broadcom.aiops.field.oiconn.data.PolledPayload;
import com.broadcom.aiops.field.oiconn.normalize.NormalizeConfig;

public class AvevaPIConsumer extends RESTConsumer {
	static Logger logger = LoggerFactory.getLogger(AvevaPIConsumer.class);
	
	//private List<String> severityMaps = Arrays.asList( new String[] { "NORMAL_ALARM_1_NOOPEN_NOCLOSE_NOALARM" } );
	private Map<String,Map<String,String>> severityMaps;
	private Map<String,String> itemStatuses = new HashMap<String,String>();   // Keep track of alarm status by element/attribute

	private ArrayNode allElements;
	private RESTConnection caconn = null;

	public AvevaPIConsumer(ConsumerConfig _config, BlockingQueue<PolledPayload> outQ) {
		super(_config, outQ);
	}
	
	@Override
	public boolean extraInit() {
		boolean retval = true;
		
		logger.info( "Processing extra initialization" );
		
		loadSeverityMaps();
		
		String caEndpoint = dsConfig.getSettings().get( "connaccel_endpoint" );
		if ( caEndpoint == null ) 
			throw new com.broadcom.aiops.field.utils.InvalidConfigurationException( "Missing 'connaccel_endpoint' in settings" );
		
		logger.info( "Creating ConnAccel connection to " + caEndpoint );
		caconn = new RESTConnection( caEndpoint );
		if ( caconn == null ) {
			logger.error( "Error creating connection to ConnAccel" );
			retval = false;
		}
		
		return retval;
	}
	
	@Override
	protected void pollInventory() {
		allElements = nf.arrayNode();
		List<String> pollGroups = Arrays.asList( (config.getSetting( "groups" )).split( "," ) );

		MdrDataProcessorConfig invPollConfig = dsConfig.getDPConfigForType( DataCategory.INVENTORY );
		NormalizeConfig normCfg = invPollConfig.getNormalizer();
		
		// Initialize the normalizer set
		toNormalizer = new HashSet<String>();
		
		// This is a hack to be addressed when we genericize this code
		List<CollectorConfig> collectors = dsConfig.getCollectorsForCategory( DataCategory.INVENTORY );
		CollectorConfig collector = null;
		for ( CollectorConfig coll : collectors ) 
			if ( "Element".equals( coll.getMdrType() )) {
				collector = coll;
				break;
			}
				
		if ( collector == null ) {
			logger.error( "Missing collector definition - can't process inventory");
		}
		
		for ( String group : pollGroups ) {
			logger.info( "Polling group " + group );
			
			String groupQueryUri = "";
			try {
				groupQueryUri = "/elements?path=" + URLEncoder.encode( config.getSetting( "basePath" ) + "\\" + group, "UTF-8" );
			}
			catch ( Exception ex ) {
				logger.error( "Error parsing group path" );
				return;
			}
			
			try {
				logger.debug( "group query uri = " + groupQueryUri );
				JsonNode results = mdrConn.executeGetJson(groupQueryUri, null );
				String grpWebId = results.get( "WebId" ).asText();
				logger.info( "Group webid: " + grpWebId );
				
				String elementsUri = "/elements/" + grpWebId + "/elements";
				results = mdrConn.executeGetJson( elementsUri, null );
				
				ArrayNode elementsArr = ( ArrayNode ) results.get( "Items" );
				logger.info( "Group has " + elementsArr.size() + " elements" );
				
				String attrQryUri, pointQryUrl;
				int recCnt = 0;
				for ( Object elem : elementsArr ) {
					
					if ( ++recCnt > maxRecs ) {
						logger.info( "Stopping at " + maxRecs + " elements" );
						break;
					}
					
					ObjectNode elemNode = (ObjectNode) elem;
					
					String webId = elemNode.get( "WebId" ).asText();
					String elemName = elemNode.get( "Name" ).asText();
					logger.info( "Processing " + elemName );
					
					attrQryUri = "/elements/" + webId + "/attributes";
					
					JsonNode attrResults = mdrConn.executeGetJson( attrQryUri, null);
					ArrayNode attrArr = ( ArrayNode )attrResults.get( "Items" );

					ArrayNode pollAttrs = nf.arrayNode();
					for ( Object attr : attrArr ) {
						ObjectNode attrNode = ( ObjectNode ) attr;
						String attrName = null;
						try {
							attrName = attrNode.get( "Name" ).asText();
							if ( "PI Point".equals( attrNode.get( "DataReferencePlugIn" ).asText()) ) {
								pointQryUrl = attrNode.get( "Links" ).get( "Point" ).asText();
								
								try {
									JsonNode pointResults = mdrConn.executeGetJson( pointQryUrl, null, true );
									if ( pointResults != null && "Digital".equals( pointResults.get( "PointType" ).asText() )) {
										String mapDomain = pointResults.get( "DigitalSetName" ).asText();
										if ( severityMaps.get( mapDomain ) != null ) {
											ObjectNode pollAttrObj = nf.objectNode();
											pollAttrObj.put( "id", attrNode.get( "WebId" ).asText() );
											pollAttrObj.put( "name", attrName );
											pollAttrObj.put( "mapDomain", mapDomain);
											logger.info( "Adding attribute " + attrName + ", mapDomain = " + mapDomain );
											pollAttrs.add( pollAttrObj );
										}
									}
								}
								catch ( Exception pointEx ) {
									logger.error( "Error querying point data " + pointEx.getMessage() );
								}
								
							}
						}
						catch ( Exception ex ) {
							logger.error( "Error polling " + attrName + " - skipping: " + ex.getMessage() );
							logger.trace( "Stack trace", ex );
						}
					} // * for attr *
					
					
					if ( pollAttrs.size() > 0 ) {
						ObjectNode elemObj = nf.objectNode();
						elemObj.put( "pigroup", group );
						elemObj.put( "id", webId );
						elemObj.put( "name", elemName );
						elemObj.set("pollAttrs", pollAttrs );
						logger.info( "Adding " + elemName + " to poll list " );
						allElements.add( elemObj );
					}
					else
						logger.info( "No attributes to poll for " + elemName );
					
				} // *for elem*
				
			}
			catch ( Exception ex ) {
				logger.error( "Error polling elements: " + ex.getMessage(), ex );
			}
			
			// Set date up for normalizer
			int resultCnt = processInvResults( collector, allElements, null, 0 );

			logger.info( resultCnt + " total elements processed" );
			
			sendToNormalizer( "Element", normCfg );
			
					
		} // * for group * 
		
		logger.info( "Inventory set contains " + allElements.size() + " elements" );
		
	}
	
	@Override
	protected void pollAlerts() {
		
		logger.info( "Start Aveva PI poll status poll cycle" );
		
		String valueUri, itemKey, itemVal = null, severity;
		JsonNode results;
		
		for ( Object o : allElements ) {
			ObjectNode elemObj = (ObjectNode) o;
			logger.info( "Processing " + elemObj.get( "name" ).asText() );
			
			for ( Object o2 : (ArrayNode) elemObj.get( "pollAttrs" ) ) {
				ObjectNode attrObj = (ObjectNode) o2;

				boolean postAlarm = false;
				try {
					valueUri = "/streams/" + attrObj.get( "id" ).asText() + "/value";
					results = mdrConn.executeGetJson( valueUri, null );
					itemKey = elemObj.get( "name" ).asText() + ":" + attrObj.get( "name" ).asText();
					itemVal = results.get( "Value" ).asText();
					
					if ( itemStatuses.get( itemKey ) == null ) { // Never seen yet
						itemStatuses.put( itemKey, itemVal );
						postAlarm = ( !"normal".equalsIgnoreCase( itemVal ));
					}
					else if ( !itemVal.equals( itemStatuses.get( itemKey )) ) {
						itemStatuses.put( itemKey, itemVal );
						postAlarm = true;
					}
					
					logger.debug( attrObj.get( "name" ).asText() + " : " + itemVal + " @ " + results.get( "Timestamp" ).asText() );

				}
				catch ( Exception ex ) {
					logger.error( "Error processing PI point data: ", ex );
				}
					
				if ( postAlarm ) 
					try {
						logger.debug( "Value changed - posting to OI" );
						severity = getSeverity( attrObj.get( "mapDomain" ).asText(), itemVal );
						if ( "maperror".equals( severity ) )
							logger.error( "Severity map error for " + attrObj.get( "mapDomain" ).asText() + " : " + itemVal );
						else
							postAlert( elemObj, attrObj, severity );
					}
					catch ( Exception ex ) {
						logger.error( "Error posting alert to OI for " + attrObj.get( "name" ).asText() );
					}
			}
		}
		
	} // end postAlerts
	
	/*
	 * postAlert - Post an alert to OI
	 */
	private void postAlert( ObjectNode elemObj, ObjectNode attrObj, String severity ) {
		ObjectNode payload = nf.objectNode();
		
		try {
			payload.put( "element", elemObj.get( "name" ).asText() );
			payload.put( "element_id", elemObj.get( "id" ).asText() );
			payload.put( "attribute", attrObj.get( "name" ).asText() );
			payload.put( "severity", severity );
			String alertKey = elemObj.get( "id" ).asText() + "-" + attrObj.get( "name" ).asText();
			payload.put( "alertKey", alertKey );
			
			boolean success = caconn.callAPI( "/postAlert?evtsource=aveva", payload.toString() );
			if ( !success )
				logger.error( "Error posting alert to OI " + caconn.getResponse() );
			else {
				logger.info( "Alert " + alertKey + " posted to OI " );
				if ( logger.isTraceEnabled() )
					logger.trace( caconn.getResponse() );
			}
		}
		catch ( Exception ex ) {
			logger.error( "Error posting alert to ConnAccel " + ex.getMessage() );
		}
			
	}
	
	
	private String getSeverity( String mapName, String statusValue ) {		
		Map<String,String> domainMap = severityMaps.get( mapName );
		
		if ( domainMap == null ) 
			return "maperror";
		
		String severity = domainMap.get( statusValue.toUpperCase() );
		if ( severity == null )
			return "maperror";
		else
			return severity;
	}
	
	
	private void loadSeverityMaps() {
		severityMaps = new HashMap<String,Map<String,String>>();
		
		ArrayNode mapsArr = dsConfig.getSettings().getAsArray( "severityMaps" );
		
		if ( mapsArr == null ) {
			logger.error( "severityMaps not found" );
			throw new com.broadcom.aiops.field.utils.InvalidConfigurationException( "Missing 'severityMaps' in PI config metadata" );
		}
		
		for ( Object o : mapsArr ) {
			ObjectNode mapNode = (ObjectNode) o;
			
			try {
				String mapName = mapNode.get( "mapname" ).asText();
				String dataStr = mapNode.get( "mappings" ).asText();
				
				Map<String,String> map = new HashMap<String,String>();
				
				String[] pairs = dataStr.split( ";" );
				for ( String pair : pairs ) {
					String[] pairdata = pair.split( "," );
					map.put( pairdata[0], pairdata[1] );
				}
				
				severityMaps.put( mapName, map );
				logger.info( "Loaded severity map: " + mapName );
			}
			catch ( Exception ex ) {
				throw new com.broadcom.aiops.field.utils.InvalidConfigurationException( "Error parsing severityMaps", ex );
			}
		}
		
	}
}
 
