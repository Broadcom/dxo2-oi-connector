package com.broadcom.aiops.field.oiconn.connect;
import java.io.*;
import java.util.*;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;

public class TASQuery {
	
	TASConnection conn;
	ObjectMapper mapper = new ObjectMapper();
	String queryBody;
	ObjectNode queryObj;
	ObjectNode filterObj;
	String[] selectAttrList;
	
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	static final Logger logger = LogManager.getLogger( TASQuery.class );
	
	public TASQuery( TASConnection _conn, String[] _attrList ) {
		conn = _conn;
		selectAttrList = _attrList;
		
		genQueryObjShell();
	}
	
	public TASQuery( TASConnection _conn, String query ) {
		conn = _conn;
		queryBody = query;
	}
	
	public JsonNode execute() {
		return conn.executeQuery( this );
	}
	
	public void genQueryBody() throws IOException {
		if ( queryBody == null ) {
			queryBody = "{}";
		}
	}
	
	public String getQueryBody() throws IOException {
		if ( queryBody == null ) 
			genQueryBody();
		
		return queryBody;
	}
	
	public void genQueryObjShell() {
		queryObj = nf.objectNode();
		filterObj = nf.objectNode();
		queryObj.set( "filter", filterObj );
		queryObj.put( "projection", "NO_TYPE" );
		
		if ( selectAttrList != null && selectAttrList.length > 0) {
			ArrayNode attrs = nf.arrayNode();
			for ( String attr : selectAttrList ) 
				attrs.add( attr );
			ObjectNode attrNode = nf.objectNode();
			attrNode.set( "attributes", attrs );
			queryObj.set( "projectionFilter", attrNode );
		}
	}
}
