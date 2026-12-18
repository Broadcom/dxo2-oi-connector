package com.ca.field.connector;

import java.util.*;
import java.util.concurrent.atomic.*;
import java.io.*;
import java.lang.reflect.Constructor;

import org.jdom2.*;
import org.apache.log4j.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;

import com.ca.usm.ucf.utils.*;

import com.ca.field.connector.config.*;
import com.ca.field.connector.data.*;
import com.ca.field.connector.snmp.*;

import com.broadcom.aiops.dxoi.connect.*;
import com.broadcom.aiops.dxoi.data.*;
import com.broadcom.aiops.dxoi.jsondoc.*;
import com.broadcom.aiops.field.utils.OIUtils;

public class ConnectorInstance {
	ConnectorAccelerator mainConn;
	AtomicReference<ConnectorConfig> connRef;
	ConnectorConfig conn;
	String instanceName;
	//ConnectorConfig cfgData;
	BaseMdrProcessor processor;
	List<Element> listenerCfg = new ArrayList<Element>();
	EntityChangeSubscriptionManager changeEvtMgr;
	boolean isMockMode = false;
	String mockDataDir = ".";
	String forwardEndpoint;
	RESTConnection fwdConn;
	
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	Logger logger = Logger.getLogger(getClass());
	
	//JJM 2025-10-17 - Modify to use AtomicRef for connector Config
	public ConnectorInstance( AtomicReference<ConnectorConfig> _conn, ConnectorAccelerator _mainConn ) {
		connRef = _conn;
		conn = connRef.get();
		mainConn = _mainConn;

		isMockMode = conn.isMockMode();
		
		instanceName = conn.getID();	
	}
	
	public String getName() {
		return instanceName;
	}
	
	public ConnectorType getType() {
		return getConfig().getType();
	}
	
	public String getProduct() {
		return getConfig().getProduct();
	}
	
	public ConnectorConfig getConfig() {
		return connRef.get();
	}
	
	public List<Element> getListenerCfg() {
		return getConfig().getListeners();
	}

	public boolean isMockMode () {
		return isMockMode;
	}
	
	public EntityChangeSubscriptionManager getChgEvtMgr() {
		return changeEvtMgr;
	}
	
	public String getMockFile( String fileName ) {
		return mockDataDir + "/" + fileName;
	}
	
	public boolean isDXOI() {
		return getConfig().isDXOI();
	}
	
	public String getHostName() {
		return mainConn.getHostName();
	}
	
	public Boolean isInitialized() {
		boolean retval = false;
		
		if ( processor != null )
			retval = processor.isInitialized();
		
		return retval;		
	}
	
	public void initProcessor() throws ProcessorInitException {
		
		Class procClass = conn.getProcClass();
		String className = "";
		
		if ( processor == null && procClass != null ) {
			
		    try {
	            Class[] parameterTypes = { this.getClass() };
	            Constructor constructor = procClass.getConstructor(parameterTypes);
	            if (constructor != null) {
	                Object[] constructorParameteres = { this };
	                processor = (BaseMdrProcessor) constructor.newInstance(constructorParameteres);
	            }
	        } catch (ClassCastException e1) {
	            throw new ProcessorInitException("\"" + className + "\" is not a subclass of \"ALogReader\"",e1);
	        } catch (NoSuchMethodException e1) {
	            throw new ProcessorInitException("The constructor with parameters (BaseMdrProcessor) was not found for class \"" + className + "\"",e1);
	        } catch (InstantiationException e1) {
	            throw new ProcessorInitException("Could not create an instance of class \"" + className + "\"",e1);
	        } catch (IllegalAccessException e1) {
	            throw new ProcessorInitException("Could not access constructor with parameters (BaseMdrProcessor) of class \"" + className + "\"",e1);
	        } catch (Throwable e1) {
	        	logger.error( e1 );
	            throw new ProcessorInitException("Could not create an instance of the MdrProcessor \"" + className + "\"" +
	            		" because " + e1.getMessage(),e1);
	        }
		}
	}
		
	public BaseMdrProcessor getProcessor() throws ProcessorInitException {

		/*
		if ( processor == null ) {
			if ( conn.connType == ConnectorType.JAVA ) {
				if ( "AutoSys".equalsIgnoreCase( conn.id ))
					processor = new AutoSysProcessor( this );
			}
			else
				processor = new BaseMdrProcessor( this );
		}
		*/
		
		if ( processor == null )
			initProcessor();
		
		return processor;
	}
	
	public IMdrDataSource initDataSource() {
		IMdrDataSource ds = null;
		
		if ( conn.getType() == ConnectorType.FILE ) {
			ds = new FileDataSource( conn );		
		}
		
		if ( ds == null ) {
			if ( getProcessor() != null )
				ds = getProcessor().initDataSource( conn );
		}
		else
			if ( !ds.initialize() )
				ds = null;		
		
		return ds;
	}

	public String normalizeSummary( String summaryTxt ) {
		return mainConn.normalizeSummary( summaryTxt );
	}
	
	public void normalize( Map<String,String> map ) {
		mainConn.normalize( map );
	}
	
	public List<String> getUserClassKeys( String className ) {
		return mainConn.getUserClassKeys( className ) ;
	}
	
	public List<String> getDefaultClassKeys( String className ) {
		return mainConn.getDefaultClassKeys( className );
	}
	
	public SNMPConfig getSnmpConfig() {
		return mainConn.getSnmpConfig();
	}

	public void publishChanges( Collection<Map<String,String>> updates ) {
		mainConn.publishChanges( updates );
	}
	
	public void publishCIsToDXOI( Collection<Map<String,String>> updates ) {
		List<ObjectNode> vertices = new ArrayList<ObjectNode>();
		for ( Map<String,String> ciMap : updates ) {
			ObjectNode vertex = createVertex( ciMap );
			if ( vertex != null )
				vertices.add( vertex );
		}
		
		logger.info( vertices.size() + " items to post to OI" );
		if ( vertices.size() > 0 )
			postToTAS( vertices, getConfig().getTtlDays() );
		
	}
	
	public void publishToDXOI( Map<String,String> alertMap, Map<String,String> ciMap ) {
		boolean alertOnly = ( ciMap == null );
		boolean ciOnly = ( alertMap == null );
		
		if ( ciMap != null )
			logger.trace( "ciMap product = '" + ciMap.get( "product" ) + "'" );
		
		// Build alarm Document
		JarvisDocument alarmDoc = new JarvisDocument( getConfig().getCohortID(), "itoa_alarms_custom", "1" );
		JarvisDocument ciDoc = null;
		ObjectNode tasDoc = nf.objectNode();
		
		if ( !ciOnly ) {
			ObjectNode body = nf.objectNode();
			for ( String key : alertMap.keySet() )
				if ( key.equals( "external_ids" )) {
					ArrayNode idsArr = nf.arrayNode();
					idsArr.add( alertMap.get( key ) );
					body.set( "external_ids", idsArr);
				}
				else
					body.put( key, alertMap.get( key ));
			alarmDoc.addDoc( body );
	
			logger.debug( "Alarm doc" );
			logger.debug( ConnUtils.getJsonString( alarmDoc.getDocument() ));
		}
			
		if ( !alertOnly ) {
			// Build CI Docs for Jarvis 
			// No longer need to post inv to Jarvis
			if ( conn.postJarvisInv() ) {
				logger.debug( "Creating Jarvis doc" );
				ciDoc = new JarvisDocument( conn.getCohortID(), "itoa_inventory_custom", "1" );
				logger.debug( "Jarvis doc created" );
				
				ObjectNode ciBody = nf.objectNode();
				for ( String key : ciMap.keySet() ) 
					ciBody.put( key,  ciMap.get( key ));
				ciBody.set( "group", nf.arrayNode() );
				
				ArrayNode tagsArr = nf.arrayNode();
				tagsArr.add( "ConnAccel" );
				ciBody.set( "tags", tagsArr );
				ciDoc.addDoc( ciBody );
			}
			
			//Build CI Doc for TAS
			tasDoc.put( "ttl", 86400 * 7 * 1000 );    // week in milliseconds
			ObjectNode graph = nf.objectNode();
			ArrayNode vertexArr = nf.arrayNode();
			
			ObjectNode ciVertex = nf.objectNode();
			//JJM 2023-02-15 - Remove tenant/cohort ID and legacy $$ syntax
			//String externalID = "CUSTOM:" + conn.getCohortID() + "$$" + ciMap.get( "product" ) + "$$" + ciMap.get( "ci_unique_id" );
			//JJM 2024-4-15 - Support not including product in externalId
			String externalID;
			if ( getConfig().prodInId() )
				externalID = "CUSTOM:" + ciMap.get( "product" ) + ":" + ciMap.get( "ci_unique_id" );
			else
				externalID = "CUSTOM:" + ciMap.get( "ci_unique_id" );
				
			ciVertex.put( "externalId", externalID );
			ObjectNode attrs = nf.objectNode();
			
			if ( attrs.get( "name" ) == null )
				attrs.put( "name", ciMap.get( "hostname" ));
			if ( ciMap.get( "type" ) == null && ciMap.get( "configuration_item_type" ) != null )
				attrs.put( "type", ciMap.get( "configuration_item_type" ).toUpperCase() );  // For some reason TAS likes types in UpperCase
			attrs.put( "tenant_id", getConfig().getCohortID());
			for ( String key : ciMap.keySet() ) 
				attrs.put( key,  ciMap.get( key ));
			
			ArrayNode ipAddrArr = nf.arrayNode();
			if ( ciMap.get( "ipAddress" ) != null )
				ipAddrArr.add( ciMap.get( "ipAddress" ));
			ArrayNode macAddrArr = nf.arrayNode();
			if ( ciMap.get( "macAddress" ) != null )
				macAddrArr.add( ciMap.get( "macAddress" ));
			
			attrs.set( "ipAddresses", ipAddrArr );
			attrs.set( "macAddresses", macAddrArr );
			
			ciVertex.set( "attributes", attrs );
			vertexArr.add( ciVertex );
			graph.set( "vertices", vertexArr );
			tasDoc.set( "graph",  graph);

			/*
			catch ( Throwable t ) {
				logger.error( "Something weird happened", t);
			}
			finally {
				logger.debug( "Here we are" );
			}
			*/
			
			if ( conn.postJarvisInv() ) {
				logger.debug( "Jarvis CI" );
				logger.debug( ConnUtils.getJsonString( ciDoc.getDocument()));
			}
			
			//JJM 2024-05-10 If we have a ciMap then we're going to post it
			//if ( conn.postInv() ) {
				logger.debug( "TAS doc" );
				logger.debug( ConnUtils.getJsonString( tasDoc ));
			//}
				
		}
		else {
			logger.debug( "Alert only mode " );
		}
			
		if ( getConfig().isPostOK() ) {
			logger.info( "Attempting to connect to Jarvis" );
			JarvisConnection jvconn = new JarvisConnection( conn.getApiEndpoint(), conn.getCohortID() );
			
			//jvconn.postDocument( alarmDoc, alertMap.get( "timestamp" ));
			logger.info( "Posting alarm to DX OI" );
			jvconn.callAPI( "/ingestion", ConnUtils.getJsonString( alarmDoc.getDocument() ));
			
			//JJM if we don't want to postinv - don't send a CI map
			//if ( conn.postInv() && !alertOnly ) {
			if ( !alertOnly ) {
				if ( conn.postJarvisInv() ) {
					logger.info( "Posting Jarvis Inventory" );
					jvconn.callAPI( "/ingestion", ConnUtils.getJsonString( ciDoc.getDocument() ));
				}
				
				TASConnection tasconn = new TASConnection( getConfig().getTasEndpoint(), getConfig().getCohortID() );
				tasconn.setToken( conn.getTASKey() );
				tasconn.callAPI( "/tas/graph/store", ConnUtils.getJsonString( tasDoc ));
			}
			else
				logger.debug( "No CI or posting Inventory disabled");
		}
		else
			logger.debug( "Posting to OI disabled" );
			
		//mainConn.publishToDXOI(alertMap, ciMap);
	}
	
	ObjectNode createVertex( Map<String,String> ciMap ) {
		ObjectNode vertex = nf.objectNode();
		
		String type = ciMap.get( "type" );
		String name = ciMap.get( "name" );
		if ( type == null || name == null ) {
			logger.warn( "'type' or 'name' missing from map - unable to process, map = " + ciMap.toString() );
			return null;
		}
		
		String product = ciMap.get( "product" );
		if ( product == null ) {
			product = "ConnAccel";
			ciMap.put( "product", product );
		}
		
		String ciUniqueId = ciMap.get( "ci_unique_id" );
		if ( ciUniqueId == null ) {
			ciUniqueId = type + ":" + name;
			ciMap.put( "ci_unique_id", ciUniqueId );
		}
			
		String vertexId;
		if ( product.equalsIgnoreCase( "Spectrum" )) {
			String landscape = ciMap.get( "landscape" );
			String modelHandle = ciMap.get( "modelHandle" );
			if ( landscape == null || modelHandle == null ) {
				logger.warn( "'landscape' and 'modelHandle' required for Spectrum CIs" );
				return null;
			}
			vertexId = "NETWORK_SPECTRUM:" + landscape + "_" + modelHandle;
		}
		else
			vertexId = "CUSTOM:" + ciUniqueId;
		
		vertex.put( "externalId", vertexId );
		ObjectNode attrsNode = nf.objectNode();
		for ( Map.Entry<String,String> entry : ciMap.entrySet() ) 
			attrsNode.put( entry.getKey(), entry.getValue() );
		vertex.set( "attributes", attrsNode );
		
		logger.debug( "Vertex: " + vertex.toString() );
		
		return vertex;
	}
	
	boolean postToTAS( List<ObjectNode> vertices, int ttlDays ) {
		boolean retval = true;
		int invBatchSize = 500;
		
		int batchCnt = 0, numBatches = 0;
		
		// Post Vertices to OI TAS
		TASDocument tasdoc = new TASDocument( ttlDays );
		for ( ObjectNode v : vertices ) {
			tasdoc.addVertex( v );
			++batchCnt;
			
			if ( batchCnt % invBatchSize == 0 ) {
				++numBatches;
				
				retval = postBatchToTAS( tasdoc, "vertices_" + numBatches );
				tasdoc = new TASDocument( ttlDays );
				if ( !retval )
					break;
			}
		}
	
		if ( retval && batchCnt % invBatchSize != 0 )
			retval = postBatchToTAS( tasdoc, "vertices_" + ++numBatches );
		
		return retval;

	}
	
	boolean postBatchToTAS( TASDocument tasdoc, String batchName ) {
		return postBatchToTAS( tasdoc, batchName, true );
	}
	
	boolean postBatchToTAS( TASDocument tasdoc, String batchName, boolean logJson ) {
		boolean retval;
		
		logger.info( "TAS batch - " + tasdoc.getVertexCnt() + " vertices, " + tasdoc.getEdgeCnt() + " edges" );
		if ( getConfig().isPostOK() ) {
			logger.info( "Posting data to TAS - " + batchName );
			retval = postGraphToTAS( tasdoc.getDoc() );
		}
		else {
			retval = true;
			logger.warn( "postok = false. Nothing published" );			
		}

		//TODO Make this work
		/*
		if ( logJson )
			writeJson( tasdoc.getDoc(), batchName + "_" + System.currentTimeMillis() + ".json" );
		*/

		return retval;
	}

	boolean postGraphToTAS( JsonNode graph ) {
		TASConnection tasconn = new TASConnection( conn.getTasEndpoint(), conn.getCohortID() );
		tasconn.setToken( getConfig().getTASKey() );

		boolean success = tasconn.callAPI( "/tas/graph/store", graph.toString(), false );
		if ( !success )
			logger.error( "TAS post failed, status = " + tasconn.getRespStatus() );
		
		return success;
	}

	
	public void checkForward( Map<String,String> alertMap ) {
		ConnectorConfig conn = connRef.get();
		boolean isForwardOk = conn.isForwardOk();
	
		if ( isForwardOk ) {
			String xmlPayload = createXmlBody( alertMap );
			String endpoint = conn.getForwardEndpoint();
			
			if ( endpoint != null && !endpoint.equals( "logonly" )) {
				RESTConnection fwdConn = getFwdConn( endpoint );
				logger.debug( "Forwarding alert to " + endpoint + ": " + xmlPayload );

				if ( !fwdConn.callAPI( "/postAlert", xmlPayload ) )
					logger.error( "Response: " + fwdConn.getResponse() );
				else
					logger.trace( "Response: " + fwdConn.getResponse() );
				
			}
			else
				logger.debug( "Would forward alert " + xmlPayload );
		}
		else
			logger.debug( "Forwarding disabled" );
	}
		
	String createXmlBody( Map<String,String> map ) {
		StringBuffer sb = new StringBuffer();
		
		sb.append( "<ConnectorData>\n" );
		
		for ( Map.Entry<String,String> entry : map.entrySet() ) 
			sb.append( "\t<property tag=\"" + entry.getKey() + "\" value=\"" + entry.getValue() + "\"/>\n" );
		
		sb.append( "</ConnectorData>\n" );
		
		return sb.toString();
	}
	
	RESTConnection getFwdConn( String endpoint ) {
		
		if ( fwdConn == null ) {
			fwdConn = new RESTConnection( endpoint, null, "application/xml" );
		}
		
		return fwdConn;
	}
	
	public int getCIPollInterval() {
		return getConfig().getCIPollInterval();
	}
	
	public int getAlertPollInterval() {
		return getConfig().getAlertPollInterval();
	}
}
		
