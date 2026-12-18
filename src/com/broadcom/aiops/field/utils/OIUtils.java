package com.broadcom.aiops.field.utils;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.Date;
import java.sql.*;
import java.text.*;
import java.security.*;

import org.apache.log4j.*;

//import org.apache.logging.log4j.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.core.type.*;

import com.broadcom.aiops.dxoi.jsondoc.*;
import com.broadcom.aiops.dxoi.connect.*;
public class OIUtils {

	static Logger logger = Logger.getLogger( OIUtils.class );
	JsonNode findSvcQryObj;
	static ObjectMapper mapper = new ObjectMapper();
	static String tenantId;
	static List<String> allSvcNames;
	static String metricId = "0";
	static TASConnection tasconn;
	static boolean postOk = false;
	
	static SimpleDateFormat utcDateFmt = new SimpleDateFormat( "yyyy-MM-dd'T'HH:mm:ssZ" );
	
	static {
		utcDateFmt.setTimeZone( TimeZone.getTimeZone( "UTC" ));
	}
	
	public OIUtils() {
	}
	
	public static void setPostOk( boolean val ) {
		postOk = val;
	}
	
	public static void setTenant( String _tenant ) {
		tenantId = _tenant;
	}
	
	public static String getTenantId() {
		return tenantId;
	}
	
	/*
	public static JarvisConnection getJarvisConn() {
		return oiConfig.jvconn;
	}
	
	public static String getProxyHost() {
		return oiConfig.proxyHost;
	}
	
	public static Integer getProxyPort() {
		return oiConfig.proxyPort;
	}
	*/
	
	
	public static boolean isPostOk() {
		return postOk;
	}
	
	
	/*
	public static String getSvcPostUrl() {
		return oiConfig.svcPostUrl;
	}
	
	public static String getSvcMgmtRoute() {
		return oiConfig.svcmgmtroute;
	}
	*/
	
	static public List<String> getTASAttrList( JsonNode tasQryResults, String attrName ) {
		
		ArrayNode vertices = (ArrayNode) tasQryResults.get( "vertices" );
		allSvcNames = new ArrayList<String>();
		
		Iterator<JsonNode> iter = vertices.elements();
		while ( iter.hasNext() ) {
			ObjectNode vertexNode = (ObjectNode) iter.next();
			ObjectNode attrs = (ObjectNode) vertexNode.get( "attributes" );
			JsonNode nameObj = attrs.get( attrName );
		
			if ( nameObj != null )
				allSvcNames.add ( nameObj.asText() );
		}
	
		return allSvcNames;
	}
	
	/*
	static public boolean postRelsToTAS( Collection<TASRelationship> edges, float ttlDays ) {
		return postRelsToTAS( edges, ttlDays, true, "relationships" );
	}
	
	static public boolean postRelsToTAS( Collection<TASRelationship> edges, float ttlDays, boolean logJson ) {
		return postRelsToTAS( edges, ttlDays, logJson, "relationships" );
	}

	static public boolean postRelsToTAS( Collection<TASRelationship> edges, float ttlDays, boolean logJson, String batchName ) {
		TASDocument tasdoc = new TASDocument( ttlDays );
		
		for ( TASRelationship rel : edges )
			tasdoc.addRel( rel );
		
		boolean retval = postBatchToTAS( tasdoc, batchName, logJson );
		
		return retval;
	}
	*/
	
	static public boolean postToTAS( List<ObjectNode> vertices, int ttlDays ) {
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
	
	static public boolean postBatchToTAS( TASDocument tasdoc, String batchName ) {
		return postBatchToTAS( tasdoc, batchName, true );
	}
	
	static public boolean postBatchToTAS( TASDocument tasdoc, String batchName, boolean logJson ) {
		boolean retval;
		
		logger.info( "TAS batch - " + tasdoc.getVertexCnt() + " vertices, " + tasdoc.getEdgeCnt() + " edges" );
		if ( isPostOk() ) {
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
	
	/*
	static public TASDocument generateTASDoc( List<TASVertex> vertices , int ttlDays ) {
		TASDocument doc = new TASDocument( ttlDays );
		
		for ( TASVertex v : vertices ) 
			doc.addVertex( v );
		
		return doc;
	}
	*/
	
	//TODO Make this work
	/*
	static public JsonNode loadJsonFile( String fileName ) {
		ObjectMapper mapper = new ObjectMapper();
		
		String filePath = oiConfig.getInputDir() + "/" + fileName;
		
		JsonNode rootDoc = null;
		try {
			rootDoc = mapper.readTree( new File ( filePath ));
		}
		catch ( IOException ex ) {
				logger.error( "Unable to process input " + filePath + "\n " + ex.getMessage() );
		}

		return rootDoc;
	}
	*/
	
	/*
	static public String writeJson( JsonNode jsonObj, String fileName ) {
		return oiConfig.writeJson( jsonObj, fileName );
	}
	
	public static void writeFile( String filePrefix, String strData ) throws IOException {
		String filePath = oiConfig.outputDir + "/" + filePrefix + "_" + System.currentTimeMillis();
		
		OIAccelerator.writeToFile( filePath, strData );
	}
	*/
	
	public static String getJsonProperty( JsonNode node, String propName ) {
		return getJsonProperty( node, propName, "" );
	}
	
	public static String getJsonProperty( JsonNode objNode, String propName, String defaultVal ) {
		String retval = defaultVal;
		
		JsonNode node = objNode.get( propName );
		if ( node == null && propName.length() > 0 ) {
			boolean tryAgain = true;
			char firstChar = propName.charAt(0);
			if ( Character.isLowerCase( firstChar ) )
				firstChar = Character.toUpperCase( firstChar );
			else if ( Character.isUpperCase( firstChar )) 
				firstChar = Character.toLowerCase( firstChar );
			else
				tryAgain = false;
			
			if ( tryAgain ) {
				String newName = Character.toString( firstChar );
				if ( propName.length() > 1 )
					newName = newName + propName.substring( 1 );
				node = objNode.get( newName );
			}
		}
		
		if ( node != null )
			retval = node.asText();
		
		return retval;
	}
	
	/*
	public static List<String> getJsonPropertyAsList( JsonNode jsonObj, String propName ) throws InvalidConfigurationException {
		
		List<String> retArr = new ArrayList<String>();
		
		ArrayNode arrObj = (ArrayNode) jsonObj.get( propName );
		if ( arrObj != null )
			try {
				retArr = mapper.readValue( arrObj.traverse(), new TypeReference<ArrayList<String>>() {} );
			}
			catch ( Exception ex ) {
				throw new InvalidConfigurationException( "Error reading metric names", ex );
			}
		else
			throw new InvalidConfigurationException( "Config property " + propName + " not found" );
		
		return retArr;
		
	}
	*/
	
	public static Set<String> getStringSet( ArrayNode arrObj ) {
		Set<String> valset = new HashSet<String>();
		
		int invCnt = 0;
		Iterator<JsonNode> iter = arrObj.elements();
		while ( iter.hasNext() ) {
			JsonNode node = iter.next();
			if ( node.isTextual() )
				valset.add( node.asText() );
			else
				++invCnt;
		}
		
		if ( invCnt > 0 )
			logger.warn( "Ignored " + invCnt + "non-textual array entries" );
		
		return valset;
	}
	
	static public String formatUTCTime( java.util.Date timeStamp ) {
		StringBuilder sb = new StringBuilder( utcDateFmt.format(timeStamp));
		
		return sb.toString();
	}	
	
	public static String getHash( String input ) throws NoSuchAlgorithmException {
		 MessageDigest md = MessageDigest.getInstance("SHA-1" );
		 byte[] bytes = md.digest(input.getBytes());
		 StringBuilder sb = new StringBuilder();
		 for ( int i=0; i< bytes.length ;i++ )  
		    sb.append( Integer.toString((bytes[i] & 0xff) + 0x100, 16).substring(1) );
		          
		 return sb.toString();
	}
	
    public static String getJsonString( JsonNode doc ) {
    	ObjectWriter ow = new ObjectMapper().writer().withDefaultPrettyPrinter();
    	
    	String jsonBody = "";
    	try { 
    		jsonBody = ow.writeValueAsString( doc );
    	}
    	catch ( JsonProcessingException ex ) {
    		logger.error( "Invalid Json" );
    	}
    	
    	return jsonBody;
    }
    
	public static boolean postGraphToTAS( JsonNode graph ) {
		TASConnection tasconn = getTASConn();
		boolean success = tasconn.callAPI( "/tas/graph/store", graph.toString(), false );
		if ( !success )
			logger.error( "TAS post failed, status = " + tasconn.getRespStatus() );
		
		return success;
	}
	
	public static String getNextMetricId() {
		metricId = ( new Integer( Integer.parseInt(metricId) + 1 )).toString();
		
		return metricId;
	}
	
	public static void setTASConn( TASConnection conn ) {
		tasconn = conn;
	}
	
	public static TASConnection getTASConn() {
		return tasconn;
	}
}
