package com.broadcom.aiops.field.datautils;

import java.util.*;
import java.io.*;

import org.apache.logging.log4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

public class ESUtils {

	static Logger logger = LogManager.getLogger( Utils.class );
	static ObjectMapper mapper = new ObjectMapper();
	static JsonNodeFactory nf = JsonNodeFactory.instance;

	public static List<JsonObject> getFilteredResults( JsonNode queryResponse, List<String> attrList ) throws InvalidDataException {
		List<JsonObject> results = new ArrayList<JsonObject>();
		
		try {
			//JsonObject respObj = new JsonObject( queryResponse );
			ArrayNode hitsArr = (ArrayNode) queryResponse.get( "hits" ).get( "hits" );
			
			logger.debug( hitsArr.size() + " hits returned" );
			for ( JsonNode hitObj : hitsArr ) {
				JsonNode sourceData = hitObj.get( "_source" );
				if ( sourceData == null )
					throw new InvalidDataException( "'_source' not found" );
				
				ObjectNode newObj = nf.objectNode();
				
				for ( String attr : attrList ) {
					JsonNode dataObj = sourceData.get( attr );
					if ( dataObj != null)
						newObj.set( attr, dataObj );
				}
				
				results.add( new JsonObject( newObj ) );
			}
			
		}
		catch ( InvalidDataException ex2 ) {
			throw ex2;
		}
		catch ( Exception ex ) {
			throw new InvalidDataException( "Error parsing query response", ex );
		}
		
		return results;
	}
	
	public static void main( String[] args ) throws Exception {
		ObjectNode inputObj = (ObjectNode) mapper.readTree( new File( "esreadtest.json" ));
		
		List<JsonObject> results = getFilteredResults( inputObj, Arrays.asList( new String[] { "alarm_unique_id", "status" } ));
		
		System.out.println( results.size() + " results returned" );
		
		ArrayNode resultArr = nf.arrayNode();
		for ( JsonObject obj : results )
			resultArr.add( obj.getNode(null) );
		
		mapper.writerWithDefaultPrettyPrinter().writeValues( new File( "esreadtestresults.json" ));
		
	}
	
}
